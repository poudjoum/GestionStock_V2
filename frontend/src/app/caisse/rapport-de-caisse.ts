import { Component, ElementRef, OnInit, computed, inject, input, signal, viewChild } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { EnTetePage, Section, Statut } from '../design';
import { messageDErreur } from '../noyau/erreurs';
import { imprimerEnA4 } from '../noyau/impression';
import { libelleDuMode } from '../noyau/reglements';
import { Session } from '../noyau/session';
import { Billetage } from './billetage';
import {
  CaisseSessions,
  LIBELLE_STATUT,
  LigneBilletage,
  RapportCaisse,
  TON_STATUT,
  libelleDestination,
  lignesDe,
  totalDe,
} from './caisse.service';
import { TableauTiroirs } from './tableau-tiroirs';

/**
 * Le rapport d'un tiroir, et ce que le gerant en fait.
 *
 * Une caisse cloturee se valide ici : le gerant recompte ce qu'on lui remet, voit l'ecart se
 * calculer pendant qu'il compte, et l'explique s'il y en a un. Une caisse restee ouverte — le
 * caissier est parti — se cloture ici a sa place.
 */
@Component({
  selector: 'app-rapport-de-caisse',
  imports: [
    DatePipe,
    DecimalPipe,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    EnTetePage,
    Section,
    Statut,
    Billetage,
    TableauTiroirs,
  ],
  template: `
    <div class="page mx-auto max-w-6xl">
      @if (chargement()) {
        <div class="squelette h-64"></div>
      } @else if (rapport(); as r) {
        @let s = r.session;
        <gs-en-tete-page [titre]="'Caisse de ' + s.nomCaissier"
                         [sousTitre]="(s.nomSite ?? '') + ' — ouverte le ' + (s.ouverteLe | date: 'd MMMM y à HH:mm')">
          <a mat-button routerLink="/caisses"><mat-icon>arrow_back</mat-icon> Caisses</a>
          <button mat-stroked-button (click)="imprimer()"><mat-icon>print</mat-icon> Imprimer</button>
        </gs-en-tete-page>

        @if (erreur(); as m) {
          <p class="message-erreur" role="alert"><mat-icon aria-hidden="true">error_outline</mat-icon><span>{{ m }}</span></p>
        }

        <!-- Ce qui s'imprime : le rapport, sans les formulaires. -->
        <div #feuille class="grid gap-4">
          <div class="flex flex-wrap items-center gap-3">
            <gs-statut [ton]="tons[s.statut]">{{ libelles[s.statut] }}</gs-statut>
            <span class="gs-encre-2">Caissier : {{ s.nomCaissier }} · {{ s.nomSite }}</span>
            @if (s.clotureeLe) { <span class="gs-encre-2">· Clôturée le {{ s.clotureeLe | date: 'd/MM à HH:mm' }}</span> }
            @if (s.valideeLe) { <span class="gs-encre-2">· Validée par {{ s.nomValidateur }} le {{ s.valideeLe | date: 'd/MM à HH:mm' }}</span> }
          </div>

          <div class="grid items-start gap-4 lg:grid-cols-[minmax(0,1fr)_320px]">
            <gs-section titre="Espèces et chèques">
              <app-tableau-tiroirs [especes]="r.especes" [cheques]="r.cheques" />
            </gs-section>
            <gs-section titre="Autres encaissements" description="Ils ne sont pas dans le tiroir : on les rapproche du relevé.">
              <table class="gs-tableau w-full">
                <tbody>
                  @for (a of r.autres; track a.mode) {
                    <tr><td>{{ libelleDuMode(a.mode) }} <span class="code">{{ a.nombre }}×</span></td>
                        <td class="gs-num valeur">{{ a.montant | number: '1.0-0' }} F</td></tr>
                  } @empty {
                    <tr><td class="gs-encre-3" colspan="2">Aucun</td></tr>
                  }
                  @if (r.bonsAchat; as b) {
                    <tr><td>Bons d’achat <span class="code">hors recette</span></td>
                        <td class="gs-num valeur">{{ b.montant | number: '1.0-0' }} F</td></tr>
                  }
                  <tr><th>Total encaissé</th><th class="gs-num">{{ r.totalEncaisse | number: '1.0-0' }} F</th></tr>
                </tbody>
              </table>
            </gs-section>
          </div>

          @if (r.nombreApresValidation > 0) {
            <p class="note">
              <mat-icon aria-hidden="true">schedule</mat-icon>
              <span>{{ r.encaisseApresValidation | number: '1.0-0' }} F ({{ r.nombreApresValidation }} encaissement(s))
                sont arrivés après la validation : des ventes faites hors ligne. Le rapport validé n’en tient pas compte.</span>
            </p>
          }

          <gs-section titre="Sorties et versements">
            @if (r.mouvements.length === 0) {
              <p class="gs-encre-3">Aucun mouvement.</p>
            } @else {
              <table class="gs-tableau w-full">
                <thead><tr><th>Heure</th><th>Nature</th><th>Motif</th><th>Référence</th><th class="gs-num">Montant</th></tr></thead>
                <tbody>
                  @for (m of r.mouvements; track m.id) {
                    <tr>
                      <td>{{ m.date | date: 'HH:mm' }}</td>
                      <td>{{ m.type === 'VERSEMENT' ? 'Versement · ' + libelleDestination(m.destination) : 'Dépense' + (m.categorie ? ' · ' + m.categorie : '') }}</td>
                      <td>{{ m.motif }}{{ m.beneficiaire ? ' — ' + m.beneficiaire : '' }}</td>
                      <td class="gs-code">{{ m.reference ?? '' }}</td>
                      <td class="gs-num valeur">{{ m.montant | number: '1.0-0' }} F{{ m.mode === 'CHEQUE' ? ' (' + m.nombreCheques + ' chq)' : '' }}</td>
                    </tr>
                  }
                </tbody>
              </table>
            }
          </gs-section>

          <div class="grid gap-4 md:grid-cols-3">
            @for (b of billetages(); track b.titre) {
              <gs-section [titre]="b.titre">
                @if (b.lignes.length === 0) {
                  <p class="gs-encre-3">Pas de billetage.</p>
                } @else {
                  <table class="gs-tableau w-full">
                    <tbody>
                      @for (l of b.lignes; track l.coupure) {
                        <tr><td class="nombre">{{ l.coupure | number: '1.0-0' }}</td><td class="gs-num">× {{ l.quantite }}</td>
                            <td class="gs-num nombre">{{ l.coupure * l.quantite | number: '1.0-0' }}</td></tr>
                      }
                    </tbody>
                  </table>
                }
              </gs-section>
            }
          </div>

          @if (r.commentaireCloture || r.observationValidation) {
            <gs-section titre="Commentaires">
              @if (r.commentaireCloture) { <p><strong>À la clôture :</strong> {{ r.commentaireCloture }}</p> }
              @if (r.observationValidation) { <p><strong>À la validation :</strong> {{ r.observationValidation }}</p> }
            </gs-section>
          }

          <div class="signatures">
            <div>Le caissier</div>
            <div>Le gérant</div>
          </div>
        </div>

        <!-- La validation du gerant. -->
        @if (peutValider()) {
          <gs-section titre="Valider : ce que vous recevez" class="mt-6 block"
                      description="Recomptez l’argent remis. L’écart se calcule pendant que vous comptez.">
            <div class="grid items-start gap-4 lg:grid-cols-2">
              <app-billetage [(quantites)]="recu" libelle="Espèces reçues" />
              <div class="grid gap-3">
                <div class="flex gap-3">
                  <mat-form-field appearance="outline" class="w-32" subscriptSizing="dynamic">
                    <mat-label>Nb chèques</mat-label>
                    <input matInput type="number" min="0" [ngModel]="chequesNombre()" (ngModelChange)="chequesNombre.set($event)" />
                  </mat-form-field>
                  <mat-form-field appearance="outline" class="flex-1" subscriptSizing="dynamic">
                    <mat-label>Montant des chèques</mat-label>
                    <input matInput type="number" min="0" [ngModel]="chequesMontant()" (ngModelChange)="chequesMontant.set($event)" />
                  </mat-form-field>
                </div>
                <p class="ecart" [class.danger]="ecartEspeces() !== 0 || ecartCheques() !== 0">
                  Écart espèces : <strong>{{ ecartEspeces() > 0 ? '+' : '' }}{{ ecartEspeces() | number: '1.0-0' }} F</strong>
                  · chèques : <strong>{{ ecartCheques() > 0 ? '+' : '' }}{{ ecartCheques() | number: '1.0-0' }} F</strong>
                </p>
                <mat-form-field appearance="outline" subscriptSizing="dynamic">
                  <mat-label>Observation{{ ecartEspeces() !== 0 || ecartCheques() !== 0 ? ' (obligatoire)' : '' }}</mat-label>
                  <textarea matInput rows="3" [ngModel]="observation()" (ngModelChange)="observation.set($event)"></textarea>
                </mat-form-field>
                @if (erreurAction(); as m) {
                  <p class="message-erreur" role="alert"><mat-icon aria-hidden="true">error_outline</mat-icon><span>{{ m }}</span></p>
                }
                <div class="flex justify-end">
                  <button mat-flat-button [disabled]="envoi()" (click)="valider()">
                    <mat-icon>verified</mat-icon> Valider la caisse
                  </button>
                </div>
              </div>
            </div>
          </gs-section>
        }

        <!-- La cloture a la place d'un caissier parti. -->
        @if (peutCloturer()) {
          <gs-section titre="Clôturer à la place du caissier" class="mt-6 block"
                      description="Le caissier est parti sans fermer son tiroir : comptez-le pour lui.">
            <div class="grid items-start gap-4 lg:grid-cols-2">
              <app-billetage [(quantites)]="compte" libelle="Espèces comptées" />
              <div class="grid gap-3">
                <div class="flex gap-3">
                  <mat-form-field appearance="outline" class="w-32" subscriptSizing="dynamic">
                    <mat-label>Nb chèques</mat-label>
                    <input matInput type="number" min="0" [ngModel]="chequesNombre()" (ngModelChange)="chequesNombre.set($event)" />
                  </mat-form-field>
                  <mat-form-field appearance="outline" class="flex-1" subscriptSizing="dynamic">
                    <mat-label>Montant des chèques</mat-label>
                    <input matInput type="number" min="0" [ngModel]="chequesMontant()" (ngModelChange)="chequesMontant.set($event)" />
                  </mat-form-field>
                </div>
                <mat-form-field appearance="outline" subscriptSizing="dynamic">
                  <mat-label>Commentaire</mat-label>
                  <textarea matInput rows="2" [ngModel]="observation()" (ngModelChange)="observation.set($event)"></textarea>
                </mat-form-field>
                @if (erreurAction(); as m) {
                  <p class="message-erreur" role="alert"><mat-icon aria-hidden="true">error_outline</mat-icon><span>{{ m }}</span></p>
                }
                <div class="flex justify-end">
                  <button mat-flat-button [disabled]="envoi()" (click)="cloturerALaPlace()">
                    <mat-icon>lock</mat-icon> Clôturer avec {{ totalCompte() | number: '1.0-0' }} F
                  </button>
                </div>
              </div>
            </div>
          </gs-section>
        }
      } @else if (erreur(); as m) {
        <p class="message-erreur" role="alert"><mat-icon aria-hidden="true">error_outline</mat-icon><span>{{ m }}</span></p>
      }
    </div>
  `,
  styles: `
    .ecart { margin: 0; }
    .signatures { display: none; }
    @media print {
      .signatures {
        display: grid;
        grid-template-columns: 1fr 1fr;
        gap: 48px;
        margin-top: 32px;
      }
      .signatures div { border-top: 1px solid currentColor; padding-top: 6px; height: 64px; }
    }
  `,
})
export class RapportDeCaisse implements OnInit {
  /** L'identifiant de la session, lu dans l'adresse. */
  readonly id = input.required<string>();

  private readonly service = inject(CaisseSessions);
  private readonly snack = inject(MatSnackBar);
  private readonly session = inject(Session);
  private readonly feuille = viewChild<ElementRef<HTMLElement>>('feuille');

  protected readonly rapport = signal<RapportCaisse | null>(null);
  protected readonly chargement = signal(true);
  protected readonly envoi = signal(false);
  protected readonly erreur = signal<string | null>(null);
  /** Le refus d'une validation ou d'une cloture, affiche sous le formulaire qui l'a provoque. */
  protected readonly erreurAction = signal<string | null>(null);

  protected readonly libelles = LIBELLE_STATUT;
  protected readonly tons = TON_STATUT;
  protected readonly libelleDuMode = libelleDuMode;
  protected readonly libelleDestination = libelleDestination;

  protected readonly recu = signal<Record<number, number | null>>({});
  protected readonly compte = signal<Record<number, number | null>>({});
  protected readonly totalCompte = computed(() => totalDe(this.compte()));
  protected readonly chequesNombre = signal<number | null>(null);
  protected readonly chequesMontant = signal<number | null>(null);
  protected readonly observation = signal('');

  private readonly gerant = computed(() =>
    this.session.roles().some((r) => r === 'ROLE_ADMIN' || r === 'ROLE_MANAGER'),
  );
  private readonly sienne = computed(() => this.rapport()?.session.idCaissier === this.session.moi()?.id);
  protected readonly peutValider = computed(
    () => this.gerant() && !this.sienne() && this.rapport()?.session.statut === 'CLOTUREE',
  );
  protected readonly peutCloturer = computed(
    () => this.gerant() && !this.sienne() && this.rapport()?.session.statut === 'OUVERTE',
  );

  protected readonly ecartEspeces = computed(
    () => totalDe(this.recu()) - (this.rapport()?.especes.attendu ?? 0),
  );
  protected readonly ecartCheques = computed(
    () => (this.chequesMontant() ?? 0) - (this.rapport()?.cheques.attendu ?? 0),
  );

  protected readonly billetages = computed<{ titre: string; lignes: LigneBilletage[] }[]>(() => {
    const r = this.rapport();
    return r
      ? [
          { titre: 'Billetage d’ouverture', lignes: r.session.billetageOuverture ?? [] },
          { titre: 'Billetage du caissier', lignes: r.billetageCloture },
          { titre: 'Billetage du gérant', lignes: r.billetageReception },
        ]
      : [];
  });

  ngOnInit(): void {
    this.service.rapport(Number(this.id())).subscribe({
      next: (r) => {
        this.rapport.set(r);
        this.chargement.set(false);
      },
      error: (e) => {
        this.erreur.set(messageDErreur(e, 'Ce rapport n’a pas pu être chargé.'));
        this.chargement.set(false);
      },
    });
  }

  protected valider(): void {
    const billetage = lignesDe(this.recu());
    this.envoyer(
      this.service.valider(Number(this.id()), {
        especes: billetage.length ? undefined : 0,
        billetage,
        chequesNombre: this.chequesNombre() ?? 0,
        chequesMontant: this.chequesMontant() ?? 0,
        observation: this.observation() || undefined,
      }),
      'Caisse validée.',
    );
  }

  protected cloturerALaPlace(): void {
    const billetage = lignesDe(this.compte());
    this.envoyer(
      this.service.cloturerALaPlace(Number(this.id()), {
        especes: billetage.length ? undefined : 0,
        billetage,
        chequesNombre: this.chequesNombre() ?? 0,
        chequesMontant: this.chequesMontant() ?? 0,
        commentaire: this.observation() || undefined,
      }),
      'Caisse clôturée. Elle peut maintenant être validée par un autre responsable, ou par vous.',
    );
  }

  protected imprimer(): void {
    const feuille = this.feuille()?.nativeElement;
    const r = this.rapport();
    if (feuille && r) {
      imprimerEnA4(feuille, `Caisse_${r.session.nomCaissier ?? r.session.idCaissier}_${r.session.ouverteLe.slice(0, 10)}`);
    }
  }

  private envoyer(requete: import('rxjs').Observable<RapportCaisse>, message: string): void {
    this.envoi.set(true);
    this.erreurAction.set(null);
    requete.subscribe({
      next: (r) => {
        this.rapport.set(r);
        this.envoi.set(false);
        this.recu.set({});
        this.compte.set({});
        this.chequesNombre.set(null);
        this.chequesMontant.set(null);
        this.observation.set('');
        this.snack.open(message, 'Fermer', { duration: 4000 });
      },
      error: (e) => {
        this.envoi.set(false);
        this.erreurAction.set(messageDErreur(e, 'L’opération n’a pas abouti.'));
      },
    });
  }
}
