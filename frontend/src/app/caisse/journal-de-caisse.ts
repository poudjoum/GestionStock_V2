import { Component, ElementRef, OnInit, computed, inject, signal, viewChild } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { EnTetePage, EtatVide, OptionSelecteur, Section, Selecteur, Statut, Tuile } from '../design';
import { messageDErreur } from '../noyau/erreurs';
import { imprimerEnA4 } from '../noyau/impression';
import { libelleDuMode } from '../noyau/reglements';
import { Sites } from '../noyau/sites';
import { CaisseSessions, JournalCaisse, LIBELLE_STATUT, RapportCaisse, TON_STATUT } from './caisse.service';
import { TableauTiroirs } from './tableau-tiroirs';

/** Une date au format que l'API attend, dans le fuseau du poste. */
function enJour(date: Date): string {
  const mois = `${date.getMonth() + 1}`.padStart(2, '0');
  const jour = `${date.getDate()}`.padStart(2, '0');
  return `${date.getFullYear()}-${mois}-${jour}`;
}

/**
 * Le rapport journalier de la caisse : tous les tiroirs d'une journee, leur somme, et ce qui est
 * entre sans tiroir.
 *
 * C'est le document du soir : il s'imprime ou s'enregistre en PDF. Tant qu'une caisse n'est pas
 * validee, il le dit en tete — ses chiffres peuvent encore bouger.
 */
@Component({
  selector: 'app-journal-de-caisse',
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
    EtatVide,
    Section,
    Selecteur,
    Statut,
    Tuile,
    TableauTiroirs,
  ],
  template: `
    <div class="page mx-auto max-w-6xl">
      <gs-en-tete-page titre="Journal de caisse"
                       [sousTitre]="'Le ' + (jour() | date: 'EEEE d MMMM y') + ' — ' + (nomPortee())">
        <a mat-button routerLink="/caisses"><mat-icon>arrow_back</mat-icon> Caisses</a>
        <button mat-stroked-button [disabled]="!journal()" (click)="imprimer()"><mat-icon>print</mat-icon> Imprimer</button>
      </gs-en-tete-page>

      <div class="barre-outils">
        @if (portees().length > 1) {
          <gs-selecteur aria-label="Magasin" [options]="portees()" [valeur]="idSite()" (valeurChange)="choisirSite($any($event))" />
        }
        <span class="flex-1"></span>
        <mat-form-field appearance="outline" class="w-44" subscriptSizing="dynamic">
          <mat-label>Jour</mat-label>
          <input matInput type="date" [ngModel]="jour()" (ngModelChange)="choisirJour($event)" />
        </mat-form-field>
      </div>

      @if (chargement()) {
        <div class="squelette h-64"></div>
      } @else if (erreur(); as m) {
        <p class="message-erreur" role="alert"><mat-icon aria-hidden="true">error_outline</mat-icon><span>{{ m }}</span></p>
      } @else if (journal(); as j) {
        <div #feuille class="grid gap-4">
          <h2 class="imprime-seulement gs-titre">Journal de caisse — {{ jour() | date: 'd MMMM y' }} — {{ nomPortee() }}</h2>
          @if (j.nombreNonValidees > 0) {
            <p class="note">
              <mat-icon aria-hidden="true">pending_actions</mat-icon>
              <span>{{ j.nombreNonValidees }} caisse(s) non validée(s) : ce journal n’est pas encore définitif.</span>
            </p>
          }

          <div class="tuiles">
            <gs-tuile libelle="Encaissé dans la journée" icone="point_of_sale" [valeur]="j.totalEncaisse" unite="F"
                      detail="tiroirs et bureau, hors bons d’achat" />
            <gs-tuile libelle="Écart espèces" icone="balance" [valeur]="j.totalEspeces.ecart ?? 0" unite="F"
                      [ton]="(j.totalEspeces.ecart ?? 0) < 0 ? 'danger' : 'normal'" detail="sur les caisses validées" />
            <gs-tuile libelle="Caisses" icone="account_balance_wallet" [valeur]="j.nombreSessions"
                      [detail]="j.nombreNonValidees + ' à valider ou ouverte(s)'" />
          </div>

          @if (j.nombreSessions === 0 && j.horsSession.length === 0) {
            <gs-etat-vide icone="today" titre="Rien ce jour-là" texte="Aucune caisse ouverte, aucun encaissement." />
          } @else {
            <div class="grid items-start gap-4 lg:grid-cols-[minmax(0,1fr)_340px]">
              <gs-section titre="Espèces et chèques, toutes caisses">
                <app-tableau-tiroirs [especes]="j.totalEspeces" [cheques]="j.totalCheques" [details]="false" />
              </gs-section>
              <gs-section titre="Par source">
                <table class="gs-tableau w-full">
                  <tbody>
                    <tr><td>Espèces</td><td class="gs-num valeur">{{ j.totalEspeces.encaisse ?? 0 | number: '1.0-0' }} F</td></tr>
                    <tr><td>Chèques</td><td class="gs-num valeur">{{ j.totalCheques.encaisse ?? 0 | number: '1.0-0' }} F</td></tr>
                    @for (a of j.autres; track a.mode) {
                      <tr><td>{{ libelleDuMode(a.mode) }}</td><td class="gs-num valeur">{{ a.montant | number: '1.0-0' }} F</td></tr>
                    }
                    @for (h of j.horsSession; track h.mode) {
                      <tr><td>{{ libelleDuMode(h.mode) }} <span class="code">hors caisse</span></td>
                          <td class="gs-num valeur">{{ h.montant | number: '1.0-0' }} F</td></tr>
                    }
                    @if (j.bonsAchat; as b) {
                      <tr><td class="gs-encre-3">Bons d’achat <span class="code">sans argent</span></td>
                          <td class="gs-num gs-encre-3">{{ b.montant | number: '1.0-0' }} F</td></tr>
                    }
                    <tr><th>Total</th><th class="gs-num">{{ j.totalEncaisse | number: '1.0-0' }} F</th></tr>
                  </tbody>
                </table>
              </gs-section>
            </div>

            <gs-section titre="Caisse par caisse">
              <table class="gs-tableau w-full">
                <thead>
                  <tr>
                    <th>Caissier</th><th>État</th>
                    <th class="gs-num">Attendu</th><th class="gs-num">Déclaré</th><th class="gs-num">Reçu</th>
                    <th class="gs-num">Écart</th><th class="gs-num">Sorties</th><th class="gs-num">Versements</th>
                  </tr>
                </thead>
                <tbody>
                  @for (r of j.sessions; track r.session.id) {
                    <tr class="gs-cliquable" (click)="ouvrir(r)">
                      <td><span class="designation">{{ r.session.nomCaissier }}</span>
                          <span class="code">{{ r.session.nomSite }} · {{ r.session.ouverteLe | date: 'HH:mm' }}</span></td>
                      <td><gs-statut [ton]="tons[r.session.statut]">{{ libelles[r.session.statut] }}</gs-statut></td>
                      <td class="gs-num nombre">{{ r.especes.attendu | number: '1.0-0' }}</td>
                      <td class="gs-num nombre">{{ r.especes.declare == null ? '—' : (r.especes.declare | number: '1.0-0') }}</td>
                      <td class="gs-num nombre">{{ r.especes.recu == null ? '—' : (r.especes.recu | number: '1.0-0') }}</td>
                      <td class="gs-num nombre" [class.danger]="(r.especes.ecart ?? 0) < 0">
                        {{ r.especes.ecart == null ? '—' : (r.especes.ecart | number: '1.0-0') }}</td>
                      <td class="gs-num nombre">{{ r.especes.sorties | number: '1.0-0' }}</td>
                      <td class="gs-num nombre">{{ r.especes.versements | number: '1.0-0' }}</td>
                    </tr>
                  } @empty {
                    <tr><td colspan="8" class="gs-encre-3">Aucune caisse ouverte ce jour-là.</td></tr>
                  }
                </tbody>
              </table>
            </gs-section>
          }
        </div>
      }
    </div>
  `,
  styles: `
    .tuiles { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: var(--gs-esp-3); }
    .imprime-seulement { display: none; }
    @media print { .imprime-seulement { display: block; } }
  `,
})
export class JournalDeCaisse implements OnInit {
  private readonly service = inject(CaisseSessions);
  private readonly router = inject(Router);
  private readonly sites = inject(Sites);
  private readonly feuille = viewChild<ElementRef<HTMLElement>>('feuille');

  protected readonly jour = signal(enJour(new Date()));
  /** -1 : tous les magasins. Le selecteur veut une valeur, `null` n'en est pas une. */
  protected readonly idSite = signal<number>(-1);
  protected readonly journal = signal<JournalCaisse | null>(null);
  protected readonly chargement = signal(true);
  protected readonly erreur = signal<string | null>(null);

  protected readonly libelles = LIBELLE_STATUT;
  protected readonly tons = TON_STATUT;
  protected readonly libelleDuMode = libelleDuMode;

  protected readonly portees = computed<OptionSelecteur<number>[]>(() => [
    { valeur: -1, libelle: 'Tous les magasins' },
    ...this.sites
      .sites()
      .filter((s) => s.type !== 'ENTREPOT' && s.id != null)
      .map((s) => ({ valeur: s.id!, libelle: s.nom ?? '' })),
  ]);
  protected readonly nomPortee = computed(
    () => this.portees().find((p) => p.valeur === this.idSite())?.libelle ?? 'Tous les magasins',
  );

  ngOnInit(): void {
    this.charger();
  }

  protected choisirJour(jour: string): void {
    if (jour) {
      this.jour.set(jour);
      this.charger();
    }
  }

  protected choisirSite(id: number): void {
    this.idSite.set(id);
    this.charger();
  }

  protected ouvrir(rapport: RapportCaisse): void {
    this.router.navigate(['/caisses', rapport.session.id]);
  }

  protected imprimer(): void {
    const feuille = this.feuille()?.nativeElement;
    if (feuille) {
      imprimerEnA4(feuille, `Journal_de_caisse_${this.jour()}`);
    }
  }

  private charger(): void {
    this.chargement.set(true);
    this.erreur.set(null);
    this.service.journal(this.jour(), this.idSite() === -1 ? null : this.idSite()).subscribe({
      next: (j) => {
        this.journal.set(j);
        this.chargement.set(false);
      },
      error: (e) => {
        this.erreur.set(messageDErreur(e, 'Le journal n’a pas pu être chargé.'));
        this.chargement.set(false);
      },
    });
  }
}
