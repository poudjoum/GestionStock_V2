import { Component, OnInit, computed, inject, signal, viewChild } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule, NgModel } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { EnTetePage, EtatVide, Section, Statut } from '../design';
import { messageDErreur } from '../noyau/erreurs';
import { libelleDuMode } from '../noyau/reglements';
import { Billetage } from './billetage';
import {
  CATEGORIES_DE_SORTIE,
  CaisseSessions,
  DESTINATIONS,
  Destination,
  Encaissement,
  Mouvement,
  RapportCaisse,
  SessionCaisse,
  TypeMouvement,
  libelleDestination,
  lignesDe,
  totalDe,
} from './caisse.service';
import { TableauTiroirs } from './tableau-tiroirs';

type Etape = 'chargement' | 'ouverture' | 'ouverte' | 'cloture' | 'cloturee';

/**
 * Le tiroir du caissier : l'ouvrir, y noter ce qui en sort, le fermer.
 *
 * Le caissier ne voit jamais ici ce que son tiroir devrait contenir tant qu'il est ouvert : il
 * compte d'abord, et decouvre l'ecart ensuite. C'est ce qui donne un sens a son comptage.
 */
@Component({
  selector: 'app-ma-caisse',
  imports: [
    DatePipe,
    DecimalPipe,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    EnTetePage,
    EtatVide,
    Section,
    Statut,
    Billetage,
    TableauTiroirs,
  ],
  template: `
    <div class="page mx-auto max-w-5xl">
      @switch (etape()) {
        @case ('chargement') {
          <gs-en-tete-page titre="Ma caisse" />
          <div class="squelette h-64"></div>
        }

        @case ('ouverture') {
          <gs-en-tete-page titre="Ouvrir ma caisse"
                           sousTitre="Comptez le fond remis dans votre tiroir, coupure par coupure." />
          @if (erreur(); as m) {
            <p class="message-erreur" role="alert"><mat-icon aria-hidden="true">error_outline</mat-icon><span>{{ m }}</span></p>
          }
          <gs-section titre="Fond de caisse">
            <app-billetage [(quantites)]="fond" libelle="Fond d'ouverture" />
            <div class="mt-4 flex justify-end">
              <button mat-flat-button [disabled]="envoi()" (click)="ouvrir()">
                <mat-icon>lock_open</mat-icon> Ouvrir avec {{ totalFond() | number: '1.0-0' }} F
              </button>
            </div>
          </gs-section>
          @if (dernierRapport(); as r) {
            <gs-section titre="Dernière clôture" class="mt-4 block">
              <p class="gs-encre-2">
                Caisse du {{ r.session.ouverteLe | date: 'd MMMM à HH:mm' }}, clôturée le
                {{ r.session.clotureeLe | date: 'd MMMM à HH:mm' }}.
              </p>
              <app-tableau-tiroirs [especes]="r.especes" [cheques]="r.cheques" [details]="false" />
            </gs-section>
          }
        }

        @case ('ouverte') {
          @let s = session()!;
          <gs-en-tete-page titre="Ma caisse"
                           [sousTitre]="'Ouverte le ' + (s.ouverteLe | date: 'd MMMM à HH:mm') + ' — ' + (s.nomSite ?? '')">
            <a mat-stroked-button routerLink="/comptoir"><mat-icon>point_of_sale</mat-icon> Vendre</a>
            <button mat-flat-button (click)="etape.set('cloture')"><mat-icon>lock</mat-icon> Clôturer</button>
          </gs-en-tete-page>
          @if (erreur(); as m) {
            <p class="message-erreur" role="alert"><mat-icon aria-hidden="true">error_outline</mat-icon><span>{{ m }}</span></p>
          }

          <div class="grid items-start gap-4 lg:grid-cols-2">
            <gs-section titre="Sortie ou versement" description="Tout argent qui quitte le tiroir, avec sa justification.">
              <div class="grid gap-3">
                <mat-button-toggle-group class="justify-self-start" [value]="type()" (change)="type.set($event.value)" aria-label="Nature">
                  <mat-button-toggle value="SORTIE">Dépense</mat-button-toggle>
                  <mat-button-toggle value="VERSEMENT">Versement</mat-button-toggle>
                </mat-button-toggle-group>
                <mat-button-toggle-group class="justify-self-start" [value]="mode()" (change)="mode.set($event.value)" aria-label="Moyen">
                  <mat-button-toggle value="ESPECES">Espèces</mat-button-toggle>
                  <mat-button-toggle value="CHEQUE">Chèques</mat-button-toggle>
                </mat-button-toggle-group>
                <div class="flex gap-3">
                  <mat-form-field appearance="outline" class="flex-1" subscriptSizing="dynamic">
                    <mat-label>Montant</mat-label>
                    <input matInput type="number" min="0" [ngModel]="montant()" (ngModelChange)="montant.set($event)" />
                  </mat-form-field>
                  @if (mode() === 'CHEQUE') {
                    <mat-form-field appearance="outline" class="w-32" subscriptSizing="dynamic">
                      <mat-label>Nb chèques</mat-label>
                      <input matInput type="number" min="1" [ngModel]="nombreCheques()" (ngModelChange)="nombreCheques.set($event)" />
                    </mat-form-field>
                  }
                </div>
                @if (type() === 'VERSEMENT') {
                  <mat-button-toggle-group class="justify-self-start" [value]="destination()" (change)="destination.set($event.value)" aria-label="Destination">
                    @for (d of destinations; track d.valeur) {
                      <mat-button-toggle [value]="d.valeur">{{ d.libelle }}</mat-button-toggle>
                    }
                  </mat-button-toggle-group>
                } @else {
                  <mat-form-field appearance="outline" subscriptSizing="dynamic">
                    <mat-label>Nature de la dépense</mat-label>
                    <input matInput list="categories-sortie" [ngModel]="categorie()" (ngModelChange)="categorie.set($event)" />
                    <datalist id="categories-sortie">
                      @for (c of categories; track c) { <option [value]="c"></option> }
                    </datalist>
                  </mat-form-field>
                }
                <mat-form-field appearance="outline" subscriptSizing="dynamic">
                  <mat-label>Motif</mat-label>
                  <input matInput required #champMotif="ngModel" [ngModel]="motif()" (ngModelChange)="motif.set($event)"
                         [placeholder]="type() === 'VERSEMENT' ? 'Dépôt de midi' : 'Taxi pour la livraison'" />
                </mat-form-field>
                <div class="flex gap-3">
                  <mat-form-field appearance="outline" class="flex-1" subscriptSizing="dynamic">
                    <mat-label>{{ type() === 'VERSEMENT' ? 'Remis à' : 'Payé à' }}</mat-label>
                    <input matInput [ngModel]="beneficiaire()" (ngModelChange)="beneficiaire.set($event)" />
                  </mat-form-field>
                  <mat-form-field appearance="outline" class="flex-1" subscriptSizing="dynamic">
                    <mat-label>{{ type() === 'VERSEMENT' ? 'N° de bordereau' : 'N° de pièce' }}</mat-label>
                    <input matInput [ngModel]="reference()" (ngModelChange)="reference.set($event)" />
                  </mat-form-field>
                </div>
                <div class="flex justify-end">
                  <button mat-flat-button [disabled]="envoi() || !mouvementPret()" (click)="enregistrerMouvement()">
                    <mat-icon>outbox</mat-icon> Enregistrer
                  </button>
                </div>
              </div>
            </gs-section>

            <gs-section titre="Mouvements du tiroir">
              <p class="gs-encre-2 mb-3">Fond d'ouverture : <strong class="nombre">{{ s.fondOuverture | number: '1.0-0' }} F</strong></p>
              @if (mouvements().length === 0) {
                <gs-etat-vide icone="outbox" titre="Aucune sortie" texte="Les dépenses et versements de la journée s’affichent ici." />
              } @else {
                <table class="gs-tableau w-full">
                  <tbody>
                    @for (m of mouvements(); track m.id) {
                      <tr>
                        <td>
                          <gs-statut [ton]="m.type === 'VERSEMENT' ? 'neutre' : 'alerte'">
                            {{ m.type === 'VERSEMENT' ? 'Versement' : 'Dépense' }}
                          </gs-statut>
                          <span class="designation">{{ m.motif }}</span>
                          <span class="code">
                            {{ m.date | date: 'HH:mm' }}
                            {{ m.type === 'VERSEMENT' ? '· ' + libelleDestination(m.destination) : (m.categorie ? '· ' + m.categorie : '') }}
                            {{ m.reference ? '· ' + m.reference : '' }}
                          </span>
                        </td>
                        <td class="gs-num valeur">
                          {{ m.montant | number: '1.0-0' }} F
                          @if (m.mode === 'CHEQUE') { <span class="code">{{ m.nombreCheques }} chèque(s)</span> }
                        </td>
                        <td class="gs-num">
                          <button mat-icon-button aria-label="Supprimer ce mouvement" [disabled]="envoi()" (click)="supprimer(m)">
                            <mat-icon>delete</mat-icon>
                          </button>
                        </td>
                      </tr>
                    }
                  </tbody>
                </table>
              }
            </gs-section>
          </div>

          <!-- Les ventes du tiroir, une par une et sans total : la cloture reste a l'aveugle. -->
          <gs-section titre="Mes ventes du jour" class="mt-4 block"
                      [description]="encaissements().length + (encaissements().length > 1 ? ' encaissements' : ' encaissement') + ' dans ce tiroir.'">
            @if (encaissements().length === 0) {
              <gs-etat-vide icone="point_of_sale" titre="Aucune vente" texte="Les ventes encaissées dans votre tiroir s’affichent ici." />
            } @else {
              <table class="gs-tableau w-full">
                <thead><tr><th>Heure</th><th>Facture</th><th>Client</th><th>Moyen</th><th class="gs-num">Montant</th></tr></thead>
                <tbody>
                  @for (e of encaissements(); track e.id) {
                    <tr>
                      <td class="nombre">{{ e.date | date: 'HH:mm' }}</td>
                      <td class="code">{{ e.numeroFacture ?? '—' }}</td>
                      <td>{{ e.client ?? 'Client comptoir' }}</td>
                      <td>{{ libelleDuMode(e.mode) }}</td>
                      <td class="gs-num valeur">
                        {{ e.montant | number: '1.0-0' }} F
                        @if (e.timbre) {
                          <span class="code">+ timbre {{ e.timbre | number: '1.0-0' }} F</span>
                        }
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            }
          </gs-section>
        }

        @case ('cloture') {
          <gs-en-tete-page titre="Clôturer ma caisse"
                           sousTitre="Comptez tout ce qui est dans le tiroir. Vous verrez l’écart une fois la clôture faite." />
          @if (erreur(); as m) {
            <p class="message-erreur" role="alert"><mat-icon aria-hidden="true">error_outline</mat-icon><span>{{ m }}</span></p>
          }
          <div class="grid items-start gap-4 lg:grid-cols-2">
            <gs-section titre="Espèces dans le tiroir">
              <app-billetage [(quantites)]="comptage" libelle="Espèces comptées" />
            </gs-section>
            <gs-section titre="Chèques et commentaire">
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
                  <textarea matInput rows="3" [ngModel]="commentaire()" (ngModelChange)="commentaire.set($event)"></textarea>
                </mat-form-field>
                <div class="flex justify-end gap-2">
                  <button mat-button (click)="etape.set('ouverte')">Revenir</button>
                  <button mat-flat-button [disabled]="envoi()" (click)="cloturer()">
                    <mat-icon>lock</mat-icon> Clôturer avec {{ totalComptage() | number: '1.0-0' }} F
                  </button>
                </div>
              </div>
            </gs-section>
          </div>
        }

        @case ('cloturee') {
          @let r = dernierRapport()!;
          <gs-en-tete-page titre="Caisse clôturée" sousTitre="Remettez l’argent et les chèques au gérant : il recomptera et validera.">
            <button mat-flat-button (click)="nouvelleOuverture()"><mat-icon>lock_open</mat-icon> Ouvrir une nouvelle caisse</button>
          </gs-en-tete-page>
          <gs-section titre="Votre comptage">
            <app-tableau-tiroirs [especes]="r.especes" [cheques]="r.cheques" [details]="false" />
            @if ((r.especes.ecartCaissier ?? 0) !== 0) {
              <p class="note mt-3">
                <mat-icon aria-hidden="true">info</mat-icon>
                <span>Votre comptage diffère de l’attendu de {{ r.especes.ecartCaissier | number: '1.0-0' }} F en espèces.
                  Le gérant le constatera en recomptant.</span>
              </p>
            }
          </gs-section>
        }
      }
    </div>
  `,
})
export class MaCaisse implements OnInit {
  private readonly service = inject(CaisseSessions);
  private readonly snack = inject(MatSnackBar);

  protected readonly etape = signal<Etape>('chargement');
  protected readonly session = signal<SessionCaisse | null>(null);
  protected readonly mouvements = signal<Mouvement[]>([]);
  protected readonly encaissements = signal<Encaissement[]>([]);
  protected readonly dernierRapport = signal<RapportCaisse | null>(null);
  protected readonly envoi = signal(false);
  protected readonly erreur = signal<string | null>(null);

  // L'ouverture
  protected readonly fond = signal<Record<number, number | null>>({});
  protected readonly totalFond = computed(() => totalDe(this.fond()));

  // Un mouvement
  protected readonly type = signal<TypeMouvement>('SORTIE');
  protected readonly mode = signal<'ESPECES' | 'CHEQUE'>('ESPECES');
  protected readonly montant = signal<number | null>(null);
  protected readonly nombreCheques = signal<number | null>(1);
  protected readonly destination = signal<Destination | null>('BANQUE');
  protected readonly categorie = signal('');
  protected readonly motif = signal('');
  /** Le champ motif, remis a neuf apres chaque enregistrement pour ne pas s'afficher en erreur. */
  private readonly champMotif = viewChild<NgModel>('champMotif');
  protected readonly beneficiaire = signal('');
  protected readonly reference = signal('');
  protected readonly mouvementPret = computed(
    () => (this.montant() ?? 0) > 0 && this.motif().trim().length > 0
      && (this.type() === 'SORTIE' || this.destination() !== null),
  );

  // La cloture
  protected readonly comptage = signal<Record<number, number | null>>({});
  protected readonly totalComptage = computed(() => totalDe(this.comptage()));
  protected readonly chequesNombre = signal<number | null>(null);
  protected readonly chequesMontant = signal<number | null>(null);
  protected readonly commentaire = signal('');

  protected readonly destinations = DESTINATIONS;
  protected readonly categories = CATEGORIES_DE_SORTIE;
  protected readonly libelleDestination = libelleDestination;
  protected readonly libelleDuMode = libelleDuMode;

  ngOnInit(): void {
    this.charger();
  }

  private charger(): void {
    this.service.courante().subscribe({
      next: (session) => {
        this.session.set(session);
        if (session) {
          this.chargerMouvements(session.id);
          this.chargerEncaissements();
          this.etape.set('ouverte');
        } else {
          this.etape.set('ouverture');
        }
      },
      error: (e) => {
        this.erreur.set(messageDErreur(e, 'Votre caisse n’a pas pu être chargée.'));
        this.etape.set('ouverture');
      },
    });
  }

  private chargerEncaissements(): void {
    this.service.mesEncaissements().subscribe({
      next: (liste) => this.encaissements.set(liste),
      error: () => this.encaissements.set([]),
    });
  }

  private chargerMouvements(id: number): void {
    this.service.rapport(id).subscribe({
      next: (r) => this.mouvements.set(r.mouvements ?? []),
      error: () => this.mouvements.set([]),
    });
  }

  protected ouvrir(): void {
    const billetage = lignesDe(this.fond());
    this.envoyer(this.service.ouvrir(billetage.length ? undefined : 0, billetage), (session) => {
      this.session.set(session);
      this.mouvements.set([]);
      this.encaissements.set([]);
      this.etape.set('ouverte');
      this.snack.open('Caisse ouverte.', 'Fermer', { duration: 3000 });
    });
  }

  protected enregistrerMouvement(): void {
    const mouvement: Mouvement = {
      type: this.type(),
      mode: this.mode(),
      montant: this.montant()!,
      nombreCheques: this.mode() === 'CHEQUE' ? (this.nombreCheques() ?? 1) : undefined,
      motif: this.motif(),
      categorie: this.type() === 'SORTIE' ? this.categorie() || undefined : undefined,
      destination: this.type() === 'VERSEMENT' ? (this.destination() ?? undefined) : undefined,
      beneficiaire: this.beneficiaire() || undefined,
      reference: this.reference() || undefined,
    };
    this.envoyer(this.service.mouvement(mouvement), (enregistre) => {
      this.mouvements.update((liste) => [...liste, enregistre]);
      this.montant.set(null);
      this.motif.set('');
      this.champMotif()?.control.markAsUntouched();
      this.beneficiaire.set('');
      this.reference.set('');
      this.categorie.set('');
      this.snack.open('Mouvement enregistré.', 'Fermer', { duration: 3000 });
    });
  }

  protected supprimer(mouvement: Mouvement): void {
    if (mouvement.id == null) {
      return;
    }
    this.envoyer(this.service.supprimerMouvement(mouvement.id), () =>
      this.mouvements.update((liste) => liste.filter((m) => m.id !== mouvement.id)),
    );
  }

  protected cloturer(): void {
    const billetage = lignesDe(this.comptage());
    this.envoyer(
      this.service.cloturer({
        especes: billetage.length ? undefined : 0,
        billetage,
        chequesNombre: this.chequesNombre() ?? 0,
        chequesMontant: this.chequesMontant() ?? 0,
        commentaire: this.commentaire() || undefined,
      }),
      (rapport) => {
        this.dernierRapport.set(rapport);
        this.session.set(null);
        this.etape.set('cloturee');
      },
    );
  }

  protected nouvelleOuverture(): void {
    this.fond.set({});
    this.comptage.set({});
    this.chequesNombre.set(null);
    this.chequesMontant.set(null);
    this.commentaire.set('');
    this.etape.set('ouverture');
  }

  private envoyer<T>(requete: import('rxjs').Observable<T>, apres: (valeur: T) => void): void {
    this.envoi.set(true);
    this.erreur.set(null);
    requete.subscribe({
      next: (valeur) => {
        this.envoi.set(false);
        apres(valeur);
      },
      error: (e) => {
        this.envoi.set(false);
        this.erreur.set(messageDErreur(e, 'L’opération n’a pas abouti.'));
      },
    });
  }
}
