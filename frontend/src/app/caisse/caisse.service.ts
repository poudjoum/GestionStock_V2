import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environnement } from '../../environnements/environnement';
import type { Page } from '../noyau/api';
import type { ModeReglement } from '../noyau/reglements';

const API = `${environnement.api}/gestiondestock/v1/caisse`;

/*
 * Les formes de l'API des tiroirs de caisse.
 *
 * Ecrites a la main, comme les quelques champs ajoutes ailleurs en attendant la regeneration : la
 * specification deployee ne connait pas encore ces routes. Elles suivent `SessionCaisseDtos` cote
 * serveur, champ pour champ ; `npm run api:types` permettra de les remplacer.
 */

export type StatutSession = 'OUVERTE' | 'CLOTUREE' | 'VALIDEE';
export type TypeMouvement = 'SORTIE' | 'VERSEMENT';
export type Destination = 'BANQUE' | 'COFFRE' | 'GERANT' | 'AUTRE';

export interface LigneBilletage {
  coupure: number;
  quantite: number;
}

export interface SessionCaisse {
  id: number;
  idSite?: number;
  nomSite?: string;
  idCaissier: number;
  nomCaissier?: string;
  statut: StatutSession;
  ouverteLe: string;
  fondOuverture: number;
  billetageOuverture?: LigneBilletage[];
  clotureeLe?: string;
  valideeLe?: string;
  idValidateur?: number;
  nomValidateur?: string;
  ecartEspeces?: number;
  ecartCheques?: number;
}

export interface Mouvement {
  id?: number;
  type: TypeMouvement;
  mode: 'ESPECES' | 'CHEQUE';
  montant: number;
  nombreCheques?: number;
  motif: string;
  categorie?: string;
  destination?: Destination;
  beneficiaire?: string;
  reference?: string;
  date?: string;
  idAuteur?: number;
}

/** Une vente encaissee dans mon tiroir : de quoi la retrouver, sans total. */
export interface Encaissement {
  id: number;
  date: string;
  numeroFacture?: string;
  client?: string;
  mode: ModeReglement;
  montant: number;
  /** Remis en plus, en especes : il est aussi dans le tiroir. */
  timbre?: number;
}

/** Ce qu'un tiroir doit contenir d'un moyen de paiement, et ce qu'on y a trouve. */
export interface Tiroir {
  mode: ModeReglement;
  fond?: number;
  encaisse?: number | null;
  nombreEncaissements?: number;
  sorties?: number;
  versements?: number;
  attendu?: number | null;
  nombreAttendu?: number | null;
  declare?: number | null;
  nombreDeclare?: number | null;
  recu?: number | null;
  nombreRecu?: number | null;
  ecartCaissier?: number | null;
  ecart?: number | null;
  ecartRemise?: number | null;
}

export interface TotalParMode {
  mode: ModeReglement;
  montant: number;
  nombre: number;
}

export interface RapportCaisse {
  session: SessionCaisse;
  /** Le caissier devant son propre tiroir ouvert : ni encaissements ni attendu. */
  aveugle: boolean;
  especes: Tiroir;
  cheques: Tiroir;
  autres: TotalParMode[];
  bonsAchat?: TotalParMode | null;
  totalEncaisse?: number | null;
  mouvements: Mouvement[];
  billetageCloture: LigneBilletage[];
  billetageReception: LigneBilletage[];
  commentaireCloture?: string;
  observationValidation?: string;
  encaisseApresValidation: number;
  nombreApresValidation: number;
}

export interface JournalCaisse {
  jour: string;
  idSite?: number | null;
  nomSite?: string | null;
  sessions: RapportCaisse[];
  totalEspeces: Tiroir;
  totalCheques: Tiroir;
  autres: TotalParMode[];
  bonsAchat?: TotalParMode | null;
  horsSession: TotalParMode[];
  totalEncaisse: number;
  nombreSessions: number;
  nombreNonValidees: number;
}

export interface ReglagesCaisse {
  caisseObligatoire: boolean;
  seuilEcart: number;
}

/** Un comptage : les especes, coupure par coupure, et les cheques. */
export interface Comptage {
  especes?: number;
  billetage?: LigneBilletage[];
  chequesNombre?: number;
  chequesMontant?: number;
}

/**
 * Les coupures du franc CFA, des plus grosses aux plus petites — l'ordre dans lequel on compte un
 * tiroir. Le billet et la piece de 500 sont une seule coupure : ils valent la meme chose.
 * On s'arrete a 5 F : les pieces de 2 et de 1 F ne circulent plus dans les commerces au Cameroun.
 */
export const COUPURES: number[] = [10000, 5000, 2000, 1000, 500, 200, 100, 50, 25, 10, 5];

/** Les quantites saisies, en lignes a envoyer : les coupures comptees a zero n'apprennent rien. */
export function lignesDe(quantites: Record<number, number | null>): LigneBilletage[] {
  return COUPURES.filter((c) => (quantites[c] ?? 0) > 0).map((c) => ({ coupure: c, quantite: quantites[c]! }));
}

export function totalDe(quantites: Record<number, number | null>): number {
  return COUPURES.reduce((somme, c) => somme + c * (quantites[c] ?? 0), 0);
}

export const LIBELLE_STATUT: Record<StatutSession, string> = {
  OUVERTE: 'Ouverte',
  CLOTUREE: 'À valider',
  VALIDEE: 'Validée',
};

export const TON_STATUT: Record<StatutSession, 'neutre' | 'alerte' | 'ok'> = {
  OUVERTE: 'neutre',
  CLOTUREE: 'alerte',
  VALIDEE: 'ok',
};

export const DESTINATIONS: { valeur: Destination; libelle: string }[] = [
  { valeur: 'BANQUE', libelle: 'Banque' },
  { valeur: 'COFFRE', libelle: 'Coffre' },
  { valeur: 'GERANT', libelle: 'Gérant' },
  { valeur: 'AUTRE', libelle: 'Autre' },
];

export function libelleDestination(d: Destination | undefined): string {
  return DESTINATIONS.find((x) => x.valeur === d)?.libelle ?? '';
}

/** Les natures de depense courantes, proposees a la saisie ; on peut en ecrire une autre. */
export const CATEGORIES_DE_SORTIE = ['Transport', 'Fournitures', 'Repas', 'Entretien', 'Achat de marchandise', 'Autre'];

@Injectable({ providedIn: 'root' })
export class CaisseSessions {
  private readonly http = inject(HttpClient);

  /** Le tiroir ouvert du compte connecte ; `null` le matin, avant l'ouverture (204). */
  courante(): Observable<SessionCaisse | null> {
    return this.http.get<SessionCaisse | null>(`${API}/sessions/courante`);
  }

  ouvrir(fond: number | undefined, billetage: LigneBilletage[]): Observable<SessionCaisse> {
    return this.http.post<SessionCaisse>(`${API}/sessions`, { fond, billetage });
  }

  /** Les ventes encaissees dans mon tiroir ouvert, les plus recentes d'abord. */
  mesEncaissements(): Observable<Encaissement[]> {
    return this.http.get<Encaissement[]>(`${API}/sessions/courante/encaissements`);
  }

  mouvement(mouvement: Mouvement): Observable<Mouvement> {
    return this.http.post<Mouvement>(`${API}/sessions/courante/mouvements`, mouvement);
  }

  supprimerMouvement(id: number): Observable<void> {
    return this.http.delete<void>(`${API}/sessions/courante/mouvements/${id}`);
  }

  cloturer(comptage: Comptage & { commentaire?: string }): Observable<RapportCaisse> {
    return this.http.post<RapportCaisse>(`${API}/sessions/courante/cloture`, comptage);
  }

  cloturerALaPlace(id: number, comptage: Comptage & { commentaire?: string }): Observable<RapportCaisse> {
    return this.http.post<RapportCaisse>(`${API}/sessions/${id}/cloture`, comptage);
  }

  valider(id: number, comptage: Comptage & { observation?: string }): Observable<RapportCaisse> {
    return this.http.post<RapportCaisse>(`${API}/sessions/${id}/validation`, comptage);
  }

  rapport(id: number): Observable<RapportCaisse> {
    return this.http.get<RapportCaisse>(`${API}/sessions/${id}`);
  }

  rechercher(statut: StatutSession | null, page = 0): Observable<Page<SessionCaisse>> {
    const params: Record<string, string | number> = { page, size: 50 };
    if (statut) {
      params['statut'] = statut;
    }
    return this.http.get<Page<SessionCaisse>>(`${API}/sessions`, { params });
  }

  journal(jour: string, idSite: number | null): Observable<JournalCaisse> {
    const params: Record<string, string | number> = { jour };
    if (idSite != null) {
      params['idSite'] = idSite;
    }
    return this.http.get<JournalCaisse>(`${API}/journal`, { params });
  }

  reglages(): Observable<ReglagesCaisse> {
    return this.http.get<ReglagesCaisse>(`${API}/reglages`);
  }

  modifierReglages(reglages: Partial<ReglagesCaisse>): Observable<ReglagesCaisse> {
    return this.http.put<ReglagesCaisse>(`${API}/reglages`, reglages);
  }
}
