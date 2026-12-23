import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environnement } from '../../environnements/environnement';
import { CategorieDepense, RegimeFiscal } from '../fiscal/fiscal.service';
import { ModeReglement } from '../noyau/reglements';

const API = `${environnement.api}/gestiondestock/v1/tresorerie`;

export type TypeCompte = 'CAISSE' | 'BANQUE' | 'MOBILE_MONEY' | 'XEN' | 'AUTRE';
export type TypeOperation = 'TRANSFERT' | 'APPORT' | 'RETRAIT' | 'ETAT' | 'AJUSTEMENT';
export type RetenueSource = 'AUCUNE' | 'LOYER' | 'HONORAIRES';
export type EtatFacture = 'A_PAYER' | 'PARTIELLE' | 'EN_RETARD' | 'PAYEE';

export interface Compte {
  id: number | null;
  nom: string | null;
  type: TypeCompte;
  numero: string | null;
  soldeDepart: number | null;
  depuis: string;
  ferme: boolean;
  /** Les moyens de paiement dont l'argent tombe aujourd'hui sur ce compte. */
  recoit: ModeReglement[];
  solde: number | null;
}

export interface SansCompte {
  moyen: ModeReglement;
  entrees: number;
  sorties: number;
}

export interface VueComptes {
  comptes: Compte[];
  total: number;
  sansCompte: SansCompte[];
}

export interface Operation {
  id: number | null;
  type: TypeOperation;
  jour: string;
  idCompte: number | null;
  idCompteDestination: number | null;
  montant: number | null;
  motif: string | null;
  reference: string | null;
}

export interface LigneReleve {
  jour: string;
  nature: string;
  libelle: string | null;
  montant: number;
  solde: number;
  idOperation: number | null;
}

export interface Releve {
  compte: Compte;
  debut: string;
  fin: string;
  soldeDebut: number;
  entrees: number;
  sorties: number;
  soldeFin: number;
  lignes: LigneReleve[];
}

export interface PaiementFournisseur {
  id: number | null;
  idCompte: number | null;
  compte: string | null;
  jour: string;
  montant: number | null;
  moyen: ModeReglement | null;
  reference: string | null;
  idSession: number | null;
  confirme: boolean;
  duTiroir: boolean;
}

export interface FactureFournisseur {
  id: number | null;
  idFournisseur: number | null;
  fournisseur: string | null;
  idCommande: number | null;
  codeCommande: string | null;
  numero: string | null;
  jour: string;
  echeance: string | null;
  categorie: string;
  libelle: string | null;
  montantTtc: number | null;
  montantTva: number | null;
  precompte: number | null;
  niuFournisseur: string | null;
  factureElectronique: boolean;
  retenue: RetenueSource;
  montantRetenue: number;
  netAPayer: number;
  alertes: string[];
  dejaPayee: boolean;
  paye: number;
  reste: number;
  etat: EtatFacture;
  reglements: PaiementFournisseur[];
}

export interface AFacturer {
  idCommande: number;
  code: string;
  idFournisseur: number;
  fournisseur: string;
  jour: string;
  etat: string;
  montant: number;
}

export interface RetenueAReverser {
  retenue: RetenueSource;
  mois: string;
  echeance: string;
  montant: number;
  verse: number;
  reste: number;
  enRetard: boolean;
}

export interface VueFactures {
  factures: FactureFournisseur[];
  aFacturer: AFacturer[];
  du: number;
  enRetard: number;
  nonFacture: number;
  precompteAnnee: number;
  retenues: RetenueAReverser[];
  regime: RegimeFiscal | null;
  honorairesARetenir: boolean;
}

export interface Tiroir {
  idSession: number;
  caissier: string;
  site: string;
}

export const TYPES_DE_COMPTE: { code: TypeCompte; libelle: string; icone: string; moyens: ModeReglement[] }[] = [
  { code: 'CAISSE', libelle: 'Caisse (espèces)', icone: 'point_of_sale', moyens: ['ESPECES'] },
  { code: 'BANQUE', libelle: 'Banque', icone: 'account_balance', moyens: ['VIREMENT', 'CHEQUE'] },
  { code: 'MOBILE_MONEY', libelle: 'Mobile Money (Orange, MTN…)', icone: 'smartphone', moyens: ['MOBILE_MONEY'] },
  { code: 'XEN', libelle: 'Xen', icone: 'qr_code_2', moyens: ['XEN'] },
  { code: 'AUTRE', libelle: 'Autre', icone: 'savings', moyens: ['AUTRE', 'ESPECES', 'VIREMENT', 'CHEQUE', 'MOBILE_MONEY'] },
];

export function typeDeCompte(code: TypeCompte) {
  return TYPES_DE_COMPTE.find((t) => t.code === code)!;
}

export const LIBELLE_NATURE: Record<string, string> = {
  ENCAISSEMENT: 'Vente encaissée',
  SORTIE_CAISSE: 'Sortie de caisse',
  VERSEMENT: 'Versement à la banque',
  ECART_CAISSE: 'Écart de caisse',
  DEPENSE: 'Dépense',
  FOURNISSEUR: 'Fournisseur',
  SALAIRE: 'Salaire',
  AVANCE: 'Avance sur salaire',
  TRANSFERT: 'Transfert',
  APPORT: 'Apport',
  RETRAIT: 'Retrait',
  ETAT: 'Impôts et cotisations',
  AJUSTEMENT: 'Correction',
};

export const TAUX_RETENUE: Record<RetenueSource, number> = { AUCUNE: 0, LOYER: 10, HONORAIRES: 5.5 };

/** A partir de ce montant, payer en especes fait perdre la deduction (articles 8 bis et 143). */
export const ESPECES_MAX = 100_000;

/** Ce que l'on garde pour les impots : sur le prix hors taxe, arrondi au franc comme le serveur. */
export function calculerRetenue(f: Pick<FactureFournisseur, 'retenue' | 'montantTtc' | 'montantTva' | 'precompte'>): number {
  return Math.round((((f.montantTtc ?? 0) - (f.montantTva ?? 0) - (f.precompte ?? 0)) * TAUX_RETENUE[f.retenue]) / 100);
}

/** La loi ne penalise les especes qu'au regime reel ; tant que le regime n'est pas dit, on previent. */
export function especesAConfirmer(f: Pick<FactureFournisseur, 'montantTtc'>, moyen: ModeReglement | null, regime: RegimeFiscal | null): boolean {
  return moyen === 'ESPECES' && regime !== 'IGS' && (f.montantTtc ?? 0) >= ESPECES_MAX;
}

@Injectable({ providedIn: 'root' })
export class Tresorerie {
  private readonly http = inject(HttpClient);

  comptes(): Observable<VueComptes> {
    return this.http.get<VueComptes>(`${API}/comptes`);
  }

  enregistrerCompte(c: Compte): Observable<Compte> {
    return c.id ? this.http.put<Compte>(`${API}/comptes/${c.id}`, c) : this.http.post<Compte>(`${API}/comptes`, c);
  }

  fermer(id: number, fermer: boolean): Observable<void> {
    return this.http.post<void>(`${API}/comptes/${id}/${fermer ? 'fermeture' : 'reouverture'}`, null);
  }

  releve(id: number, debut: string, fin: string): Observable<Releve> {
    return this.http.get<Releve>(`${API}/comptes/${id}/releve`, { params: { debut, fin } });
  }

  noter(o: Operation): Observable<Operation> {
    return this.http.post<Operation>(`${API}/operations`, o);
  }

  retirerOperation(id: number): Observable<void> {
    return this.http.delete<void>(`${API}/operations/${id}`);
  }

  categories(): Observable<CategorieDepense[]> {
    return this.http.get<CategorieDepense[]>(`${API}/categories`);
  }

  tiroirs(): Observable<Tiroir[]> {
    return this.http.get<Tiroir[]>(`${API}/tiroirs`);
  }

  factures(payees: boolean): Observable<VueFactures> {
    return this.http.get<VueFactures>(`${API}/factures`, { params: { payees } });
  }

  proposition(idCommande: number): Observable<AFacturer> {
    return this.http.get<AFacturer>(`${API}/commandes/${idCommande}/proposition`);
  }

  enregistrerFacture(f: FactureFournisseur): Observable<FactureFournisseur> {
    return f.id
      ? this.http.put<FactureFournisseur>(`${API}/factures/${f.id}`, f)
      : this.http.post<FactureFournisseur>(`${API}/factures`, f);
  }

  supprimerFacture(id: number): Observable<void> {
    return this.http.delete<void>(`${API}/factures/${id}`);
  }

  payer(id: number, p: PaiementFournisseur): Observable<FactureFournisseur> {
    return this.http.post<FactureFournisseur>(`${API}/factures/${id}/reglements`, p);
  }

  retirerPaiement(id: number, idPaiement: number): Observable<FactureFournisseur> {
    return this.http.delete<FactureFournisseur>(`${API}/factures/${id}/reglements/${idPaiement}`);
  }

  reprendre(commandes: number[], dejaPayees: boolean): Observable<VueFactures> {
    return this.http.post<VueFactures>(`${API}/reprise`, { commandes, dejaPayees });
  }

  reverser(r: { retenue: RetenueSource; mois: string; idCompte: number; jour: string; reference: string | null }): Observable<VueFactures> {
    return this.http.post<VueFactures>(`${API}/retenues`, r);
  }
}
