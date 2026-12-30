import { Injectable, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environnement } from '../../environnements/environnement';
import { ModeReglement } from '../noyau/reglements';

const API = `${environnement.api}/gestiondestock/v1/fiscal`;

export type RegimeFiscal = 'IGS' | 'REEL';
export type TypeDeclaration = 'TVA' | 'ACOMPTE' | 'TIMBRE' | 'SALAIRES' | 'CNPS' | 'IGS' | 'ANNUELLE';
export type EtatDeclaration = 'EN_COURS' | 'A_FAIRE' | 'EN_RETARD' | 'FAITE';
export type PeriodeBilan = 'MOIS' | 'TRIMESTRE' | 'ANNEE';

export interface ReglagesFiscaux {
  enregistres: boolean;
  regime: RegimeFiscal;
  activite: 'COMMERCE' | 'LIBERALE';
  centre: 'GRANDES' | 'MOYENNES' | 'LOCAL';
  societe: boolean;
  adherentCga: boolean;
  igsTrimestriel: boolean;
  salairesMensuels: boolean;
  /** Le premier jour du premier mois suivi. */
  depuis: string;
  creditTva: number | null;
  ventesAvant: number | null;
  ventesAnneePrecedente: number | null;
}

export interface VentesConnues {
  avant: number;
  anneePrecedente: number | null;
}

export interface Depense {
  id: number | null;
  jour: string;
  categorie: string;
  libelle: string | null;
  fournisseur: string | null;
  niuFournisseur: string | null;
  montantTtc: number | null;
  montantTva: number | null;
  /** Nul : une facture fournisseur pas encore payee. */
  moyen: ModeReglement | null;
  reference: string | null;
  factureElectronique: boolean;
  tvaDeductible: number | null;
  moisTva: string | null;
  /** Pourquoi la TVA ne se recupere pas ; nul quand elle se recupere. */
  tvaRefusee: string | null;
  /** Le compte d'ou l'argent est parti ; nul : celui qui recoit ce moyen de paiement. */
  idCompte: number | null;
  /** Nee d'une facture fournisseur : elle se corrige la-bas. */
  idFactureFournisseur: number | null;
}

export interface CategorieDepense {
  code: string;
  libelle: string;
  /** Fausse : la depense ne diminue pas le benefice du mois. */
  charge: boolean;
}

export interface LigneDeclaration {
  libelle: string;
  montant: number | null;
}

export interface Declaration {
  id: number | null;
  type: TypeDeclaration;
  titre: string;
  debut: string;
  fin: string;
  echeance: string;
  etat: EtatDeclaration;
  montant: number | null;
  creditReporte: number;
  lignes: LigneDeclaration[];
  note: string | null;
  faiteLe: string | null;
  reference: string | null;
  /** Rempli si les chiffres ont change depuis que la declaration est notee faite. */
  montantActuel: number | null;
}

export interface Echeancier {
  configure: boolean;
  regime: RegimeFiscal | null;
  ventesAnnee: number | null;
  plafond: number | null;
  declarations: Declaration[];
  alertes: string[];
}

export interface Poste {
  code: string;
  libelle: string;
  total: boolean;
  montant: number;
  precedent: number;
  parMois: number[];
}

export interface Bilan {
  debut: string;
  fin: string;
  debutPrecedent: string;
  finPrecedente: string;
  enCours: boolean;
  mois: string[];
  postes: Poste[];
  horsResultat: Poste[];
  alertes: string[];
}

/** Les impots et le bilan du commerce : une option que l'editeur ouvre. */
@Injectable({ providedIn: 'root' })
export class Fiscal {
  private readonly http = inject(HttpClient);

  /** L'option est-elle ouverte a ce commerce ? Fausse tant qu'on ne le sait pas. */
  readonly actif = signal(false);

  chargerEtat(): void {
    this.http.get<{ active: boolean }>(`${API}/etat`).subscribe({
      next: (etat) => this.actif.set(etat.active),
      error: () => this.actif.set(false),
    });
  }

  reglages(): Observable<ReglagesFiscaux> {
    return this.http.get<ReglagesFiscaux>(`${API}/reglages`);
  }

  regler(r: ReglagesFiscaux): Observable<ReglagesFiscaux> {
    return this.http.put<ReglagesFiscaux>(`${API}/reglages`, r);
  }

  ventesConnues(depuis: string): Observable<VentesConnues> {
    return this.http.get<VentesConnues>(`${API}/ventes-connues`, { params: { depuis } });
  }

  categories(): Observable<CategorieDepense[]> {
    return this.http.get<CategorieDepense[]>(`${API}/categories`);
  }

  depenses(debut: string, fin: string): Observable<Depense[]> {
    return this.http.get<Depense[]>(`${API}/depenses`, { params: { debut, fin } });
  }

  enregistrerDepense(d: Depense): Observable<Depense> {
    return d.id ? this.http.put<Depense>(`${API}/depenses/${d.id}`, d) : this.http.post<Depense>(`${API}/depenses`, d);
  }

  supprimerDepense(id: number): Observable<void> {
    return this.http.delete<void>(`${API}/depenses/${id}`);
  }

  echeancier(): Observable<Echeancier> {
    return this.http.get<Echeancier>(`${API}/declarations`);
  }

  noterFaite(d: Declaration, faiteLe: string, reference: string | null): Observable<Echeancier> {
    return this.http.post<Echeancier>(`${API}/declarations`, { type: d.type, debut: d.debut, faiteLe, reference });
  }

  retirer(id: number): Observable<Echeancier> {
    return this.http.delete<Echeancier>(`${API}/declarations/${id}`);
  }

  bilan(periode: PeriodeBilan, jour: string): Observable<Bilan> {
    return this.http.get<Bilan>(`${API}/bilan`, { params: { periode, jour } });
  }

  classeur(periode: PeriodeBilan, jour: string): Observable<Blob> {
    return this.http.get(`${API}/bilan.xlsx`, { params: { periode, jour }, responseType: 'blob' });
  }
}

/** La TVA comprise dans un prix paye, au taux de 19,25 %. */
export function tvaComprise(ttc: number | null): number {
  return Math.round(((ttc ?? 0) * 19.25) / 119.25);
}

/** Le premier jour de la periode voisine : `pas` vaut 1 pour la suivante, -1 pour la precedente. */
export function periodeVoisine(periode: PeriodeBilan, jour: string, pas: number): string {
  const [an, mois] = jour.split('-').map(Number);
  const duree = periode === 'MOIS' ? 1 : periode === 'TRIMESTRE' ? 3 : 12;
  const premier = Math.floor((mois - 1) / duree) * duree;
  const rang = an * 12 + premier + pas * duree;
  return `${Math.floor(rang / 12)}-${`${(rang % 12) + 1}`.padStart(2, '0')}-01`;
}

/** « décembre 2026 », « 4e trimestre 2026 », « 2026 ». */
export function nomDePeriode(periode: PeriodeBilan, debut: string): string {
  const [an, mois] = debut.split('-').map(Number);
  if (periode === 'ANNEE') {
    return `${an}`;
  }
  if (periode === 'TRIMESTRE') {
    const rang = Math.ceil(mois / 3);
    return `${rang === 1 ? '1er' : `${rang}e`} trimestre ${an}`;
  }
  return new Date(an, mois - 1, 1).toLocaleDateString('fr-FR', { month: 'long', year: 'numeric' });
}
