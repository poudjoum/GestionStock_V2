import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { EnTetePage, EtatVide, OptionSelecteur, Section, Selecteur, Statut } from '../design';
import { messageDErreur } from '../noyau/erreurs';
import { Session } from '../noyau/session';
import {
  CaisseSessions,
  LIBELLE_STATUT,
  ReglagesCaisse,
  SessionCaisse,
  StatutSession,
  TON_STATUT,
} from './caisse.service';

type Filtre = StatutSession | 'TOUTES';

/**
 * Les tiroirs de caisse, vus du bureau.
 *
 * On y arrive pour une raison : des caisses attendent d'etre validees. C'est donc le filtre par
 * defaut. Le journal du jour et les reglages sont a un clic.
 */
@Component({
  selector: 'app-controle-des-caisses',
  imports: [
    DatePipe,
    DecimalPipe,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSlideToggleModule,
    EnTetePage,
    EtatVide,
    Section,
    Selecteur,
    Statut,
  ],
  template: `
    <div class="page mx-auto max-w-6xl">
      <gs-en-tete-page titre="Contrôle des caisses"
                       sousTitre="Recomptez ce que chaque caissier vous remet, et validez : l’écart est figé à ce moment.">
        <a mat-stroked-button routerLink="/caisses/journal"><mat-icon>today</mat-icon> Journal du jour</a>
      </gs-en-tete-page>

      <div class="barre-outils">
        <gs-selecteur aria-label="Caisses" [options]="filtres" [valeur]="filtre()" (valeurChange)="choisir($any($event))" />
      </div>

      @if (chargement()) {
        <div class="squelette h-64"></div>
      } @else if (erreur(); as m) {
        <p class="message-erreur" role="alert"><mat-icon aria-hidden="true">error_outline</mat-icon><span>{{ m }}</span></p>
      } @else if (sessions().length === 0) {
        <gs-etat-vide icone="account_balance_wallet"
                      [titre]="filtre() === 'CLOTUREE' ? 'Aucune caisse à valider' : 'Aucune caisse'"
                      texte="Les caisses apparaissent ici dès qu’un caissier ouvre son tiroir." />
      } @else {
        <div class="tableau-cadre">
          <table class="gs-tableau w-full">
            <thead>
              <tr>
                <th>Caissier</th>
                <th>Ouverte le</th>
                <th>État</th>
                <th class="gs-num">Écart espèces</th>
              </tr>
            </thead>
            <tbody>
              @for (s of sessions(); track s.id) {
                <tr class="gs-cliquable" (click)="ouvrir(s)">
                  <td>
                    <span class="designation">{{ s.nomCaissier }}</span>
                    <span class="code">{{ s.nomSite }}</span>
                  </td>
                  <td>
                    {{ s.ouverteLe | date: 'd MMM, HH:mm' }}
                    @if (s.clotureeLe) { <span class="code">clôturée à {{ s.clotureeLe | date: 'HH:mm' }}</span> }
                  </td>
                  <td><gs-statut [ton]="tons[s.statut]">{{ libelles[s.statut] }}</gs-statut></td>
                  <td class="gs-num valeur" [class.danger]="(s.ecartEspeces ?? 0) < 0">
                    {{ s.ecartEspeces == null ? '—' : (s.ecartEspeces | number: '1.0-0') + ' F' }}
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      }

      @if (administrateur()) {
        <gs-section titre="Réglages de la caisse" class="mt-6 block">
          @if (reglages(); as r) {
            <div class="grid gap-4 md:grid-cols-2">
              <mat-slide-toggle [ngModel]="r.caisseObligatoire" (ngModelChange)="obligatoire.set($event)">
                Exiger une caisse ouverte pour vendre et encaisser espèces ou chèques (tous les comptes, gérant compris)
              </mat-slide-toggle>
              <mat-form-field appearance="outline" subscriptSizing="dynamic">
                <mat-label>Prévenir au-delà d’un écart de (F)</mat-label>
                <input matInput type="number" min="0" [ngModel]="r.seuilEcart" (ngModelChange)="seuil.set($event)" />
              </mat-form-field>
            </div>
            <p class="gs-encre-3 text-xs mt-2">
              Les ventes faites hors ligne passent toujours : elles ont déjà eu lieu. Le mobile money et les
              virements s’enregistrent sans caisse ouverte.
            </p>
            <div class="mt-3 flex justify-end">
              <button mat-flat-button [disabled]="!reglagesModifies()" (click)="enregistrerReglages()">Enregistrer</button>
            </div>
          }
        </gs-section>
      }
    </div>
  `,
})
export class ControleDesCaisses implements OnInit {
  private readonly service = inject(CaisseSessions);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly session = inject(Session);

  protected readonly filtre = signal<Filtre>('CLOTUREE');
  protected readonly sessions = signal<SessionCaisse[]>([]);
  protected readonly chargement = signal(true);
  protected readonly erreur = signal<string | null>(null);

  protected readonly libelles = LIBELLE_STATUT;
  protected readonly tons = TON_STATUT;
  protected readonly filtres: OptionSelecteur<Filtre>[] = [
    { valeur: 'CLOTUREE', libelle: 'À valider' },
    { valeur: 'OUVERTE', libelle: 'Ouvertes' },
    { valeur: 'VALIDEE', libelle: 'Validées' },
    { valeur: 'TOUTES', libelle: 'Toutes' },
  ];

  protected readonly administrateur = computed(() => this.session.roles().includes('ROLE_ADMIN'));
  protected readonly reglages = signal<ReglagesCaisse | null>(null);
  protected readonly obligatoire = signal<boolean | null>(null);
  protected readonly seuil = signal<number | null>(null);
  protected readonly reglagesModifies = computed(() => this.obligatoire() !== null || this.seuil() !== null);

  ngOnInit(): void {
    this.charger();
    if (this.administrateur()) {
      this.service.reglages().subscribe({ next: (r) => this.reglages.set(r), error: () => undefined });
    }
  }

  protected choisir(filtre: Filtre): void {
    this.filtre.set(filtre);
    this.charger();
  }

  protected ouvrir(session: SessionCaisse): void {
    this.router.navigate(['/caisses', session.id]);
  }

  private charger(): void {
    this.chargement.set(true);
    this.erreur.set(null);
    const statut = this.filtre() === 'TOUTES' ? null : (this.filtre() as StatutSession);
    this.service.rechercher(statut).subscribe({
      next: (page) => {
        this.sessions.set(page.content ?? []);
        this.chargement.set(false);
      },
      error: (e) => {
        this.erreur.set(messageDErreur(e, 'Les caisses n’ont pas pu être chargées.'));
        this.chargement.set(false);
      },
    });
  }

  protected enregistrerReglages(): void {
    const demande: Partial<ReglagesCaisse> = {};
    if (this.obligatoire() !== null) {
      demande.caisseObligatoire = this.obligatoire()!;
    }
    if (this.seuil() !== null) {
      demande.seuilEcart = this.seuil()!;
    }
    this.service.modifierReglages(demande).subscribe({
      next: (r) => {
        this.reglages.set(r);
        this.obligatoire.set(null);
        this.seuil.set(null);
        this.snack.open('Réglages enregistrés.', 'Fermer', { duration: 3000 });
      },
      error: (e) => this.snack.open(messageDErreur(e, 'Les réglages n’ont pas été enregistrés.'), 'Fermer'),
    });
  }
}
