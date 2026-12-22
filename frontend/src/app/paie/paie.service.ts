import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environnement } from '../../environnements/environnement';

const API = `${environnement.api}/gestiondestock/v1`;

export type StatutPeriode = 'BROUILLON' | 'VALIDEE';
export type TypeAvance = 'ACOMPTE' | 'AVANCE';
export type MoyenVersement = 'ESPECES' | 'VIREMENT' | 'MOBILE_MONEY' | 'XEN' | 'CHEQUE';
export type RegimeCnps = 'GENERAL' | 'AGRICOLE' | 'ENSEIGNEMENT';
export type GroupeRisque = 'A' | 'B' | 'C';

export const LIBELLE_VERSEMENT: Record<MoyenVersement, string> = {
  ESPECES: 'Espèces',
  VIREMENT: 'Virement',
  MOBILE_MONEY: 'Mobile Money',
  XEN: 'Xen',
  CHEQUE: 'Chèque',
};

export interface Prime {
  libelle: string;
  montant: number | null;
  /** Fausse pour un remboursement de frais : ni imposee, ni cotisee. */
  imposable: boolean;
  /** Entre dans le taux des heures supplementaires. */
  lieeAuTravail: boolean;
}

export interface Remuneration {
  id: number | null;
  effetLe: string;
  salaireBase: number | null;
  transport: number | null;
  logement: boolean;
  electricite: boolean;
  eau: boolean;
  nourriture: boolean;
  domestiques: number;
  vehicules: number;
  telephone: boolean;
  carburant: boolean;
  gardiennage: boolean;
  internet: boolean;
  primes: Prime[];
}

export interface Avance {
  id: number;
  type: TypeAvance;
  verseeLe: string;
  montant: number;
  mensualite: number;
  reste: number;
  moyen: MoyenVersement;
  motif: string | null;
}

export type NouvelleAvance = Omit<Avance, 'id' | 'reste' | 'mensualite'> & { mensualite: number | null };

export interface BulletinResume {
  id: number;
  idPeriode: number;
  mois: string;
  statut: StatutPeriode;
  idEmploye: number;
  matricule: string;
  nom: string;
  poste: string | null;
  brut: number;
  retenues: number;
  chargesPatronales: number;
  avances: number;
  netAPayer: number;
  verseLe: string | null;
  verseMoyen: MoyenVersement | null;
  verseReference: string | null;
}

export interface SalaireDEmploye {
  idEmploye: number;
  nom: string;
  remunerations: Remuneration[];
  avances: Avance[];
  bulletins: BulletinResume[];
  smig: number;
}

export interface Periode {
  id: number;
  mois: string;
  statut: StatutPeriode;
  valideeLe: string | null;
  valideePar: string | null;
  bulletins: number;
  brut: number;
  net: number;
  /** Le brut et les charges du commerce. */
  cout: number;
  verses: number;
}

export interface Cotisation {
  organisme: string;
  code: string;
  libelle: string;
  salarie: number;
  employeur: number;
  total: number;
}

export interface PeriodeDetail {
  periode: Periode;
  bulletins: BulletinResume[];
  cotisations: Cotisation[];
  aDeclarerAvantLe: string;
  sansSalaire: string[];
}

export interface HeuresSup {
  jour1: number | null;
  jour2: number | null;
  jour3: number | null;
  dimanche: number | null;
  nuit: number | null;
}

export interface LigneDeBulletin {
  code: string;
  libelle: string;
  base: number | null;
  taux: number | null;
  gain: number | null;
  retenue: number | null;
  tauxPatronal: number | null;
  chargePatronale: number | null;
}

export interface Bulletin {
  resume: BulletinResume;
  categorie: string | null;
  numeroCnps: string | null;
  niu: string | null;
  numeroEmployeur: string | null;
  embauche: string;
  heuresHebdo: number;
  joursOuvrables: number;
  joursPayes: number;
  soldeConges: number | null;
  salaireBase: number;
  brutTaxable: number;
  baseCnps: number;
  heuresSup: HeuresSup;
  primes: Prime[];
  lignes: LigneDeBulletin[];
}

export interface Versement {
  date: string;
  moyen: MoyenVersement;
  reference: string | null;
}

export interface ReglagesPaie {
  numeroEmployeur: string | null;
  regimeCnps: RegimeCnps;
  groupeRisque: GroupeRisque;
  joursCongeParMois: number;
  primeAnciennete: boolean;
}

export interface Palier {
  jusqua: number | null;
  valeur: number | null;
}

/** Les taux de la loi. Les cles suivent le serveur ; l'ecran de l'editeur les parcourt. */
export type Bareme = Record<string, number | Palier[] | null>;

export interface BaremeDate {
  effetLe: string | null;
  note: string | null;
  bareme: Bareme;
  effets: string[];
}

/** La paie : reservee a l'administrateur et au comptable, et au serveur de le redire. */
@Injectable({ providedIn: 'root' })
export class Paie {
  private readonly http = inject(HttpClient);

  reglages(): Observable<ReglagesPaie> {
    return this.http.get<ReglagesPaie>(`${API}/paie/reglages`);
  }

  regler(reglages: ReglagesPaie): Observable<ReglagesPaie> {
    return this.http.put<ReglagesPaie>(`${API}/paie/reglages`, reglages);
  }

  salaire(idEmploye: number): Observable<SalaireDEmploye> {
    return this.http.get<SalaireDEmploye>(`${API}/paie/employes/${idEmploye}`);
  }

  remunerer(idEmploye: number, r: Remuneration): Observable<SalaireDEmploye> {
    return this.http.post<SalaireDEmploye>(`${API}/paie/employes/${idEmploye}/remunerations`, r);
  }

  retirerRemuneration(idEmploye: number, id: number): Observable<SalaireDEmploye> {
    return this.http.delete<SalaireDEmploye>(`${API}/paie/employes/${idEmploye}/remunerations/${id}`);
  }

  avancer(idEmploye: number, avance: NouvelleAvance): Observable<SalaireDEmploye> {
    return this.http.post<SalaireDEmploye>(`${API}/paie/employes/${idEmploye}/avances`, avance);
  }

  annulerAvance(id: number): Observable<SalaireDEmploye> {
    return this.http.delete<SalaireDEmploye>(`${API}/paie/avances/${id}`);
  }

  periodes(): Observable<Periode[]> {
    return this.http.get<Periode[]>(`${API}/paie/periodes`);
  }

  preparer(mois: string): Observable<PeriodeDetail> {
    return this.http.post<PeriodeDetail>(`${API}/paie/periodes`, { mois });
  }

  periode(id: number): Observable<PeriodeDetail> {
    return this.http.get<PeriodeDetail>(`${API}/paie/periodes/${id}`);
  }

  recalculer(id: number): Observable<PeriodeDetail> {
    return this.http.post<PeriodeDetail>(`${API}/paie/periodes/${id}/calcul`, {});
  }

  valider(id: number): Observable<PeriodeDetail> {
    return this.http.post<PeriodeDetail>(`${API}/paie/periodes/${id}/validation`, {});
  }

  rouvrir(id: number): Observable<PeriodeDetail> {
    return this.http.post<PeriodeDetail>(`${API}/paie/periodes/${id}/reouverture`, {});
  }

  supprimer(id: number): Observable<void> {
    return this.http.delete<void>(`${API}/paie/periodes/${id}`);
  }

  verserTout(id: number, v: Versement): Observable<PeriodeDetail> {
    return this.http.post<PeriodeDetail>(`${API}/paie/periodes/${id}/versement`, v);
  }

  classeur(id: number): Observable<Blob> {
    return this.http.get(`${API}/paie/periodes/${id}/classeur.xlsx`, { responseType: 'blob' });
  }

  bulletin(id: number): Observable<Bulletin> {
    return this.http.get<Bulletin>(`${API}/paie/bulletins/${id}`);
  }

  saisir(id: number, heuresSup: HeuresSup, primes: Prime[]): Observable<Bulletin> {
    return this.http.put<Bulletin>(`${API}/paie/bulletins/${id}/elements`, { heuresSup, primes });
  }

  verser(id: number, v: Versement): Observable<PeriodeDetail> {
    return this.http.put<PeriodeDetail>(`${API}/paie/bulletins/${id}/versement`, v);
  }

  retirerVersement(id: number): Observable<PeriodeDetail> {
    return this.http.delete<PeriodeDetail>(`${API}/paie/bulletins/${id}/versement`);
  }

  bareme(effet?: string): Observable<BaremeDate> {
    return this.http.get<BaremeDate>(`${API}/plateforme/bareme-paie`, { params: effet ? { effet } : {} });
  }

  enregistrerBareme(b: BaremeDate): Observable<BaremeDate> {
    return this.http.put<BaremeDate>(`${API}/plateforme/bareme-paie`, b);
  }
}

/** « 2026-12-01 » en « décembre 2026 ». */
export function nomDuMois(iso: string): string {
  return new Date(`${iso.slice(0, 7)}-01T12:00:00`).toLocaleDateString('fr-FR', { month: 'long', year: 'numeric' });
}
