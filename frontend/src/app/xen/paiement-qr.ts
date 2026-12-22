import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  inject,
  input,
  linkedSignal,
  output,
  signal,
} from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { exhaustMap, interval, catchError, of } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { dessinerQr } from '../noyau/qr';
import { messageDErreur } from '../noyau/erreurs';
import { PaiementXen, Xen } from './xen.service';

/** Entre deux questions au serveur, pendant que le client paie. */
const CADENCE_MS = 2000;

/**
 * Le QR que le client scanne avec son application Xen, affiche jusqu'a ce qu'il paie.
 *
 * L'ecran se ferme de lui-meme : paye, expire, ou annule. `fini` porte le dernier etat — et lui
 * seul dit si l'argent est arrive : une annulation demandee trop tard revient « PAYE ».
 */
@Component({
  selector: 'gs-paiement-qr',
  imports: [DecimalPipe, MatButtonModule, MatProgressBarModule],
  template: `
    <div class="voile">
      <div class="carte" role="dialog" aria-modal="true" aria-labelledby="titre-xen">
        <h2 id="titre-xen">Payer avec Xen</h2>
        <p class="montant nombre">{{ paiement().montant | number: '1.0-0' }} F</p>

        @if (numero(); as n) {
          <p class="consigne">
            La demande est dans l’application Xen du <strong class="nombre">{{ n }}</strong>.
            Acceptez-la pour payer.
          </p>
        } @else if (dessin(); as qr) {
          <svg
            class="qr"
            role="img"
            aria-label="QR de paiement Xen"
            shape-rendering="crispEdges"
            [attr.viewBox]="'-4 -4 ' + (qr.modules + 8) + ' ' + (qr.modules + 8)"
          >
            <rect x="-4" y="-4" [attr.width]="qr.modules + 8" [attr.height]="qr.modules + 8" fill="#fff" />
            <path [attr.d]="qr.chemin" fill="#000" />
          </svg>
          <p class="consigne">Dans l’application Xen, touchez «&nbsp;Scanner pour payer&nbsp;».</p>
          <p class="code">{{ etat().reference }}</p>
        }

        <mat-progress-bar mode="indeterminate" />
        <p class="attente" aria-live="polite">
          @if (coupe()) {
            Connexion perdue, on réessaie…
          } @else if (annulation()) {
            Annulation…
          } @else {
            En attente du paiement…
          }
        </p>
        @if (erreur(); as message) {
          <p class="erreur" role="alert">{{ message }}</p>
        }
        <button mat-stroked-button class="!h-12 w-full" [disabled]="annulation()" (click)="annuler()">
          {{ libelleAnnuler() }}
        </button>
      </div>
    </div>
  `,
  styles: `
    .voile {
      position: fixed;
      inset: 0;
      z-index: 50;
      display: grid;
      place-items: center;
      padding: 16px;
      overflow: auto;
      background: rgba(0, 0, 0, 0.55);
    }
    .carte {
      width: min(100%, 24rem);
      padding: var(--gs-esp-5);
      text-align: center;
      background: var(--gs-surface);
      color: var(--gs-encre);
      border-radius: var(--gs-r-carte);
    }
    h2 {
      margin: 0;
      font: 600 var(--gs-texte-lg) / 1.3 var(--gs-police-texte);
    }
    .montant {
      margin: 4px 0 12px;
      font-size: 2.25rem;
      font-weight: 700;
      line-height: 1.1;
    }
    .qr {
      display: block;
      width: min(100%, 17rem);
      margin: 0 auto;
      border-radius: 8px;
    }
    .consigne {
      margin: 12px 0 4px;
      color: var(--gs-encre-2);
    }
    .code {
      margin: 0 0 14px;
      font: 600 1.05rem/1.4 ui-monospace, Consolas, monospace;
      letter-spacing: 0.06em;
    }
    .attente {
      margin: 10px 0 14px;
      font-size: var(--gs-texte-md);
      color: var(--gs-encre-2);
    }
    .erreur {
      margin: 0 0 12px;
      padding: 8px 12px;
      border-radius: 8px;
      background: var(--mat-sys-error-container);
      color: var(--mat-sys-on-error-container);
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PaiementQr {
  private readonly xen = inject(Xen);
  private readonly destruction = inject(DestroyRef);

  readonly paiement = input.required<PaiementXen>();
  /** Le numero a qui la demande est envoyee : sans lui, un QR. */
  readonly numero = input<string | null>(null);
  readonly libelleAnnuler = input('Annuler, payer autrement');
  readonly fini = output<PaiementXen>();

  protected readonly etat = linkedSignal(() => this.paiement());
  protected readonly dessin = computed(() => {
    const adresse = this.paiement().adresse;
    return adresse ? dessinerQr(adresse) : null;
  });
  protected readonly annulation = signal(false);
  protected readonly coupe = signal(false);
  protected readonly erreur = signal<string | null>(null);
  private termine = false;

  constructor() {
    interval(CADENCE_MS)
      .pipe(
        // Une seule question a la fois : un reseau lent n'en empile pas dix.
        exhaustMap(() =>
          this.xen.suivre(this.paiement().id).pipe(
            catchError(() => {
              this.coupe.set(true);
              return of(null);
            }),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((etat) => etat && this.recevoir(etat));
  }

  protected annuler(): void {
    this.annulation.set(true);
    this.erreur.set(null);
    this.xen
      .annuler(this.paiement().id)
      .pipe(takeUntilDestroyed(this.destruction))
      .subscribe({
        next: (etat) => {
          // Encore en attente : l'accord du client est en train de s'ecrire chez Xen. On suit.
          this.annulation.set(false);
          this.recevoir(etat);
        },
        error: (echec: unknown) => {
          this.annulation.set(false);
          this.erreur.set(messageDErreur(echec, 'Le QR n’a pas pu être annulé. Réessayez.'));
        },
      });
  }

  private recevoir(etat: PaiementXen): void {
    this.coupe.set(false);
    this.etat.set(etat);
    if (etat.statut !== 'EN_ATTENTE' && !this.termine) {
      this.termine = true;
      this.fini.emit(etat);
    }
  }
}
