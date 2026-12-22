import { Injectable, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, tap } from 'rxjs';
import { environnement } from '../../environnements/environnement';
import type { FormuleAbonnement } from '../abonnement/abonnement.service';

const API = `${environnement.api}/gestiondestock/v1`;

/** Tout sauf EN_ATTENTE est definitif : plus rien a suivre. */
export type StatutPaiementXen =
  | 'EN_ATTENTE'
  | 'PAYE'
  | 'ANNULE'
  | 'EXPIRE'
  | 'REFUSE'
  | 'ECHOUE'
  | 'REMBOURSE';

export interface PaiementXen {
  id: number;
  usage: 'VENTE' | 'ABONNEMENT';
  idFacture: number | null;
  /** En francs entiers : ce que le client paie. */
  montant: number;
  reference: string | null;
  /** Ce que porte le QR. */
  adresse: string | null;
  statut: StatutPaiementXen;
  expireLe: string | null;
  numeroClient: string | null;
  motif: string | null;
  idReglement: number | null;
}

export interface MouvementXen {
  type: string;
  reference: string | null;
  date: string;
  montant: number;
  idFacture: number | null;
  numeroFacture: string | null;
  numeroClient: string | null;
  paye: number | null;
  commission: number | null;
}

export interface CompteXen {
  disponible: boolean;
  numeroGerant: string | null;
  solde: number | null;
  mouvements: MouvementXen[];
}

/** Xen, le portefeuille commun : le QR de la caisse, le compte du commerce, l'abonnement. */
@Injectable({ providedIn: 'root' })
export class Xen {
  private readonly http = inject(HttpClient);

  /** Ce commerce encaisse-t-il avec Xen ? Faux tant qu'on ne le sait pas. */
  readonly actif = signal(false);

  chargerEtat(): void {
    this.http.get<{ disponible: boolean; actif: boolean }>(`${API}/xen/etat`).subscribe({
      next: (etat) => this.actif.set(etat.actif),
      // Sans reponse, la caisse garde ses autres moyens : rien a dire au caissier.
      error: () => this.actif.set(false),
    });
  }

  demander(idFacture: number): Observable<PaiementXen> {
    return this.http.post<PaiementXen>(`${API}/factures/${idFacture}/xen`, {});
  }

  suivre(id: number): Observable<PaiementXen> {
    return this.http.get<PaiementXen>(`${API}/xen/paiements/${id}`);
  }

  annuler(id: number): Observable<PaiementXen> {
    return this.http.delete<PaiementXen>(`${API}/xen/paiements/${id}`);
  }

  /** Le compte du commerce, ou celui de l'editeur, qui recoit les abonnements. */
  compte(editeur: boolean): Observable<CompteXen> {
    return this.http.get<CompteXen>(adresseDuCompte(editeur));
  }

  activer(editeur: boolean, numero: string): Observable<CompteXen> {
    return this.http
      .put<CompteXen>(adresseDuCompte(editeur), { numero })
      .pipe(tap(() => !editeur && this.actif.set(true)));
  }

  desactiver(): Observable<CompteXen> {
    return this.http
      .delete<CompteXen>(adresseDuCompte(false))
      .pipe(tap(() => this.actif.set(false)));
  }

  abonnementPayable(): Observable<{ payable: boolean }> {
    return this.http.get<{ payable: boolean }>(`${API}/xen/abonnement`);
  }

  payerLAbonnement(formule: FormuleAbonnement, numero: string | null): Observable<PaiementXen> {
    return this.http.post<PaiementXen>(`${API}/xen/abonnement`, { formule, numero });
  }
}

function adresseDuCompte(editeur: boolean): string {
  return editeur ? `${API}/plateforme/xen` : `${API}/xen/compte`;
}
