import { Injectable, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environnement } from '../../environnements/environnement';
import { LIBELLE_DES_ROLES, Role } from '../noyau/roles';

const API = `${environnement.api}/gestiondestock/v1`;

export type Sexe = 'F' | 'M';
export type TypeContrat = 'CDI' | 'CDD' | 'TEMPORAIRE' | 'STAGE';
export type TypeConge =
  | 'ANNUEL'
  | 'MATERNITE'
  | 'MALADIE'
  | 'ACCIDENT'
  | 'PERMISSION'
  | 'SANS_SOLDE'
  | 'INJUSTIFIEE';
export type MotifSortie =
  | 'DEMISSION'
  | 'LICENCIEMENT'
  | 'FIN_DE_CONTRAT'
  | 'RUPTURE_AMIABLE'
  | 'RETRAITE'
  | 'DECES'
  | 'ABANDON';

export const LIBELLE_CONTRAT: Record<TypeContrat, string> = {
  CDI: 'CDI',
  CDD: 'CDD',
  TEMPORAIRE: 'Temporaire ou saisonnier',
  STAGE: 'Stage',
};

export const LIBELLE_CONGE: Record<TypeConge, string> = {
  ANNUEL: 'Congé annuel',
  MATERNITE: 'Congé de maternité',
  MALADIE: 'Maladie',
  ACCIDENT: 'Accident du travail',
  PERMISSION: 'Permission exceptionnelle',
  SANS_SOLDE: 'Congé sans solde',
  INJUSTIFIEE: 'Absence injustifiée',
};

export const LIBELLE_SORTIE: Record<MotifSortie, string> = {
  DEMISSION: 'Démission',
  LICENCIEMENT: 'Licenciement',
  FIN_DE_CONTRAT: 'Fin de contrat',
  RUPTURE_AMIABLE: 'Rupture d’un commun accord',
  RETRAITE: 'Retraite',
  DECES: 'Décès',
  ABANDON: 'Abandon de poste',
};

export interface Contrat {
  id?: number | null;
  type: TypeContrat;
  debut: string | null;
  fin: string | null;
  finEssai: string | null;
  poste: string;
  categorie: string | null;
  echelon: string | null;
  heuresHebdo: number | null;
}

/** La fiche telle qu'on l'enregistre. Le contrat n'est lu qu'a la creation. */
export interface Dossier {
  matricule: string | null;
  nom: string;
  prenoms: string | null;
  sexe: Sexe | null;
  dateNaissance: string | null;
  lieuNaissance: string | null;
  numeroCni: string | null;
  numeroCnps: string | null;
  niu: string | null;
  telephone: string | null;
  email: string | null;
  adresse: string | null;
  situation: string | null;
  contactUrgence: string | null;
  idSite: number | null;
  enfants: string[];
  embauche: string | null;
  congesReprise: number | null;
  congesRepriseLe: string | null;
  /** Dispense d'impots du salarie handicape : le dernier jour de validite de sa carte. */
  carteInvaliditeAu: string | null;
  /** Exoneration patronale du premier emploi : la date de signature. */
  premierEmploiLe: string | null;
  contrat: Contrat | null;
}

export interface Employe extends Dossier {
  id: number;
  matricule: string;
  nomSite: string | null;
  embauche: string;
  anciennete: number;
  sortie: string | null;
  motifSortie: MotifSortie | null;
  contrats: Contrat[];
  conges: { acquis: number; pris: number; solde: number; ouvertLe: string };
  /** Ce qui demande un geste : fin de contrat proche, numero CNPS manquant… */
  alertes: string[];
  /** Le compte qu'il ouvre dans l'application, s'il en a un. */
  idUtilisateur: number | null;
  compte: string | null;
}

/** Quelqu'un qui a un compte, mais pas encore de dossier d'employe. */
export interface Membre {
  idUtilisateur: number;
  compte: string;
  nom: string | null;
  prenoms: string | null;
  roles: Role[];
  telephone: string | null;
  email: string | null;
  adresse: string | null;
  dateNaissance: string | null;
  idSite: number | null;
  /** Un dossier sans compte qui lui ressemble : a proposer, jamais a relier d'office. */
  idEmployeProbable: number | null;
  /** Le commerce a dit que ce n'est pas un employe. */
  ecarte: boolean;
}

/** Le metier que le role laisse deviner. L'administrateur ou l'utilisateur simple n'en disent rien. */
export function posteDe(roles: readonly Role[]): string {
  const parlants: Role[] = ['ROLE_MANAGER', 'ROLE_COMPTABLE', 'ROLE_MAGASINIER', 'ROLE_CAISSIER'];
  const role = parlants.find((r) => roles.includes(r));
  return role ? LIBELLE_DES_ROLES[role] : '';
}

export function nomDuMembre(m: Membre): string {
  return `${m.nom ?? ''} ${m.prenoms ?? ''}`.trim() || m.compte;
}

export interface Conge {
  id: number;
  idEmploye: number;
  nomEmploye: string;
  type: TypeConge;
  debut: string;
  fin: string;
  jours: number;
  paye: boolean;
  motif: string | null;
}

export interface DemandeConge {
  type: TypeConge;
  debut: string;
  fin: string;
  /** Absent : le calendrier des jours ouvrables decide. */
  jours: number | null;
  /** Absent : l'usage de ce type d'absence decide. */
  paye: boolean | null;
  motif: string | null;
}

/** Les ressources humaines : dossiers, contrats, absences. Aucun montant ne passe par ici. */
@Injectable({ providedIn: 'root' })
export class Personnel {
  private readonly http = inject(HttpClient);

  /** L'option RH et paie est-elle ouverte a ce commerce ? Fausse tant qu'on ne le sait pas. */
  readonly actif = signal(false);

  chargerEtat(): void {
    this.http.get<{ active: boolean }>(`${API}/rh/etat`).subscribe({
      next: (etat) => this.actif.set(etat.active),
      error: () => this.actif.set(false),
    });
  }

  employes(partis = false): Observable<Employe[]> {
    return this.http.get<Employe[]>(`${API}/rh/employes`, { params: { partis } });
  }

  employe(id: number): Observable<Employe> {
    return this.http.get<Employe>(`${API}/rh/employes/${id}`);
  }

  /** `compte` : a la creation, le membre de l'equipe dont c'est le dossier. */
  enregistrer(id: number | null, dossier: Dossier, compte: number | null = null): Observable<Employe> {
    return id
      ? this.http.put<Employe>(`${API}/rh/employes/${id}`, dossier)
      : this.http.post<Employe>(`${API}/rh/employes`, dossier, { params: compte ? { compte } : {} });
  }

  equipeSansDossier(): Observable<Membre[]> {
    return this.http.get<Membre[]>(`${API}/rh/equipe`);
  }

  ecarter(idCompte: number, valeur: boolean): Observable<void> {
    return this.http.put<void>(`${API}/rh/equipe/${idCompte}/ecarte`, null, { params: { valeur } });
  }

  relier(id: number, idCompte: number): Observable<Employe> {
    return this.http.put<Employe>(`${API}/rh/employes/${id}/compte/${idCompte}`, null);
  }

  detacher(id: number): Observable<Employe> {
    return this.http.delete<Employe>(`${API}/rh/employes/${id}/compte`);
  }

  enregistrerContrat(id: number, contrat: Contrat): Observable<Employe> {
    const adresse = `${API}/rh/employes/${id}/contrats`;
    return contrat.id
      ? this.http.put<Employe>(`${adresse}/${contrat.id}`, contrat)
      : this.http.post<Employe>(adresse, contrat);
  }

  partir(id: number, date: string, motif: MotifSortie): Observable<Employe> {
    return this.http.post<Employe>(`${API}/rh/employes/${id}/sortie`, { date, motif });
  }

  revenir(id: number): Observable<Employe> {
    return this.http.delete<Employe>(`${API}/rh/employes/${id}/sortie`);
  }

  conges(debut: string, fin: string): Observable<Conge[]> {
    return this.http.get<Conge[]>(`${API}/rh/conges`, { params: { debut, fin } });
  }

  absenter(idEmploye: number, demande: DemandeConge): Observable<Conge> {
    return this.http.post<Conge>(`${API}/rh/employes/${idEmploye}/conges`, demande);
  }

  annulerAbsence(id: number): Observable<void> {
    return this.http.delete<void>(`${API}/rh/conges/${id}`);
  }

  joursOuvrables(debut: string, fin: string): Observable<{ jours: number }> {
    return this.http.get<{ jours: number }>(`${API}/rh/jours-ouvrables`, { params: { debut, fin } });
  }
}

/** Une saisie vide s'envoie comme absente, et non comme un texte vide. */
export function ouNul<T extends string | null | undefined>(texte: T): string | null {
  return texte?.trim() || null;
}

/** « 2026-12-22 » en « 22/12/2026 », sans passer par un fuseau horaire. */
export function jourLisible(iso: string | null | undefined): string {
  return iso ? iso.slice(0, 10).split('-').reverse().join('/') : '—';
}
