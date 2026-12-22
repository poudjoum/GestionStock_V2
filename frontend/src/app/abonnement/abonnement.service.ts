import { Injectable, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, tap } from 'rxjs';
import { environnement } from '../../environnements/environnement';

const API = `${environnement.api}/gestiondestock/v1`;

export type StatutAbonnement = 'EN_ATTENTE' | 'ESSAI' | 'ACTIF' | 'EN_RETARD' | 'ECHU' | 'SUSPENDU';
export type FormuleAbonnement = 'MENSUELLE' | 'ANNUELLE';
export type MoyenPaiement = 'MOBILE_MONEY' | 'VIREMENT' | 'ESPECES' | 'CARTE' | 'XEN' | 'AUTRE';

export interface Paiement {
  id: number;
  formule: FormuleAbonnement;
  montant: number;
  moyen: MoyenPaiement;
  reference: string | null;
  payeLe: string;
  echeanceAvant: string | null;
  echeanceApres: string;
  enregistrePar: string | null;
}

export interface Abonnement {
  statut: StatutAbonnement;
  activee: boolean;
  inscritLe: string | null;
  echeance: string | null;
  finDeGrace: string | null;
  joursRestants: number | null;
  formule: FormuleAbonnement | null;
  prixMensuel: number | null;
  prixAnnuel: number | null;
  instructionsPaiement: string | null;
  paiements: Paiement[];
}

export interface Tarifs {
  moisOfferts: number;
  prixMensuel: number | null;
  prixAnnuel: number | null;
}

export interface InscriptionLibre {
  nomCommerce: string;
  telephone: string;
  ville: string;
  nomGerant: string;
  prenomGerant: string;
  identifiant: string;
  courriel: string;
  motDePasse: string;
  /** Le piege a robots : cache a l'ecran, toujours vide pour une personne. */
  siteWeb: string;
}

export interface InscriptionFaite {
  idEntreprise: number;
  nomCommerce: string;
  identifiant: string;
  offertJusquau: string;
}

export interface NouveauPaiement {
  formule: FormuleAbonnement;
  montant: number;
  moyen: MoyenPaiement;
  reference: string | null;
  payeLe: string | null;
}

export interface Reglages {
  prixMensuel: number | null;
  prixAnnuel: number | null;
  instructionsPaiement: string | null;
}

export const LIBELLE_STATUT: Record<StatutAbonnement, string> = {
  EN_ATTENTE: 'En attente d’activation',
  ESSAI: 'Année offerte',
  ACTIF: 'Actif',
  EN_RETARD: 'En retard',
  ECHU: 'Échu',
  SUSPENDU: 'Suspendu',
};

export const LIBELLE_FORMULE: Record<FormuleAbonnement, string> = {
  MENSUELLE: 'Mensuelle',
  ANNUELLE: 'Annuelle',
};

export const LIBELLE_MOYEN: Record<MoyenPaiement, string> = {
  MOBILE_MONEY: 'Mobile Money',
  VIREMENT: 'Virement',
  ESPECES: 'Espèces',
  CARTE: 'Carte',
  XEN: 'Xen',
  AUTRE: 'Autre',
};

/**
 * L'abonnement du commerce, lu une fois par la coque et partage : le bandeau, la page Abonnement
 * et l'assistant de demarrage lisent le meme.
 */
@Injectable({ providedIn: 'root' })
export class Abonnements {
  private readonly http = inject(HttpClient);

  /** L'abonnement du commerce connecte ; nul tant qu'il n'est pas lu, ou pour l'editeur. */
  readonly courant = signal<Abonnement | null>(null);

  charger(): Observable<Abonnement> {
    return this.http
      .get<Abonnement>(`${API}/entreprises/mienne/abonnement`)
      .pipe(tap((a) => this.courant.set(a)));
  }

  tarifs(): Observable<Tarifs> {
    return this.http.get<Tarifs>(`${API}/inscription/tarifs`);
  }

  inscrire(saisie: InscriptionLibre): Observable<InscriptionFaite> {
    return this.http.post<InscriptionFaite>(`${API}/inscription`, saisie);
  }

  // --- l'editeur -----------------------------------------------------------------------------

  activer(idCommerce: number): Observable<unknown> {
    return this.http.post(`${API}/plateforme/commerces/${idCommerce}/activation`, {});
  }

  paiements(idCommerce: number): Observable<Paiement[]> {
    return this.http.get<Paiement[]>(`${API}/plateforme/commerces/${idCommerce}/paiements`);
  }

  enregistrerPaiement(idCommerce: number, paiement: NouveauPaiement): Observable<unknown> {
    return this.http.post(`${API}/plateforme/commerces/${idCommerce}/paiements`, paiement);
  }

  reglages(): Observable<Reglages> {
    return this.http.get<Reglages>(`${API}/plateforme/reglages`);
  }

  modifierReglages(reglages: Reglages): Observable<Reglages> {
    return this.http.put<Reglages>(`${API}/plateforme/reglages`, reglages);
  }
}
