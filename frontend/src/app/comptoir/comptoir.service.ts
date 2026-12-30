import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environnement } from '../../environnements/environnement';
import type { components } from '../api/schema';
import type { ArticleDto, ClientDto, Page } from '../noyau/api';
import type { ReglementDto } from '../noyau/reglements';
import type { ResultatScanDto } from '../noyau/conditionnements';
import type { DisponibleDto } from './disponibilite';

/**
 * `codeTicket` est ajoute a la main, et c'est provisoire : `npm run api:types` lit l'API deployee,
 * qui ne le connait pas encore. Il descendra de lui-meme a la prochaine regeneration.
 */
export type VenteDto = components['schemas']['VenteDto'] & { codeTicket?: string };
export type FactureDto = components['schemas']['FactureDto'] & { codeTicket?: string; timbre?: number };
export type { ModeReglement, ReglementDto } from '../noyau/reglements';

const API = `${environnement.api}/gestiondestock/v1`;

/** Un bon d'achat lu au comptoir. Ecrit a la main, en attendant la regeneration des types. */
export interface BonDAchatDto {
  codeBon: string;
  nomMagasin?: string;
  montantFcfa: number;
  statut: 'ACTIF' | 'UTILISE' | 'EXPIRE';
  dateExpiration?: string;
  utilisable: boolean;
}

@Injectable({ providedIn: 'root' })
export class Comptoir {
  private readonly http = inject(HttpClient);

  /** Le catalogue, filtre : c'est ce que le caissier tape pour retrouver un article. */
  articles(q: string, page = 0, taille = 20): Observable<Page<ArticleDto>> {
    return this.http.get<Page<ArticleDto>>(`${API}/articles`, {
      params: { q, page, size: taille, sort: 'designation,asc' },
    });
  }

  /**
   * Ce que designe un code lu : l'article, et le conditionnement presente — le code du carton
   * n'est pas celui de la bouteille. Le code d'article reste reconnu.
   */
  scanner(code: string): Observable<ResultatScanDto> {
    return this.http.get<ResultatScanDto>(`${API}/articles/scan`, { params: { code } });
  }

  clients(q: string): Observable<Page<ClientDto>> {
    return this.http.get<Page<ClientDto>>(`${API}/clients`, { params: { q, page: 0, size: 10 } });
  }

  stockReel(idArticle: number): Observable<number> {
    return this.http.get<number>(`${API}/mouvements/stockreel/${idArticle}`);
  }

  /** Ce que ce magasin peut vendre, article par article : sans le reserve ni les lots perimes. */
  disponibles(): Observable<DisponibleDto[]> {
    return this.http.get<DisponibleDto[]>(`${API}/mouvements/disponibles`);
  }

  vendre(vente: VenteDto): Observable<VenteDto> {
    return this.http.post<VenteDto>(`${API}/ventes/create`, vente);
  }

  facturer(idVente: number): Observable<FactureDto> {
    return this.http.post<FactureDto>(`${API}/ventes/${idVente}/facture`, {});
  }

  /**
   * Enregistre l'encaissement de la facture.
   *
   * Le serveur refuse un montant qui depasse ce qui reste du : c'est lui qui tient la regle, et le
   * comptoir n'a pas a la redire — il envoie ce qu'il encaisse.
   */
  /**
   * Lit un bon d'achat avant de l'encaisser : son montant, et s'il vaut encore. Le serveur refuse
   * le bon d'un autre magasin.
   */
  verifierBon(code: string): Observable<BonDAchatDto> {
    return this.http.get<BonDAchatDto>(
      `${API}/fidelite/bons/${encodeURIComponent(code.trim())}/verifier`,
    );
  }

  regler(idFacture: number, reglement: ReglementDto): Observable<ReglementDto> {
    return this.http.post<ReglementDto>(`${API}/factures/${idFacture}/reglements`, reglement);
  }
}
