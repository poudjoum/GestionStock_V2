import { Component, OnInit, inject, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { EnTetePage, EtatVide, Tuile } from '../design';
import { messageDErreur } from '../noyau/erreurs';
import { jourLisible } from '../personnel/personnel.service';
import { iso } from '../rapports/periodes';
import { LIBELLE_NATURE, Releve, Tresorerie } from './tresorerie.service';

/** Tout ce qui est entre et sorti d'un compte pendant un mois, avec le solde apres chaque ligne. */
@Component({
  selector: 'app-releve-compte',
  imports: [DecimalPipe, FormsModule, MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule, RouterLink, EnTetePage, EtatVide, Tuile],
  template: `
    <div class="page">
      <gs-en-tete-page [titre]="releve()?.compte?.nom ?? 'Compte'" sousTitre="Ce qui est entré, ce qui est sorti, et ce qu’il reste après chaque ligne.">
        <a mat-button routerLink="/tresorerie"><mat-icon>arrow_back</mat-icon> Tous les comptes</a>
      </gs-en-tete-page>
      @if (erreur(); as m) {
        <p class="message-erreur mb-4" role="alert"><mat-icon aria-hidden="true">error_outline</mat-icon><span>{{ m }}</span></p>
      }
      <mat-form-field class="mb-4" appearance="outline" subscriptSizing="dynamic">
        <mat-label>Mois</mat-label>
        <input matInput type="month" [max]="aujourdhui.slice(0, 7)" [ngModel]="mois()" (ngModelChange)="changerMois($event)" />
      </mat-form-field>
      @if (releve(); as r) {
        <div class="mb-4 grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          <gs-tuile [libelle]="r.compte.depuis > r.debut ? 'Au ' + jour(r.compte.depuis) : 'Au début du mois'" [valeur]="r.soldeDebut" unite="F" />
          <gs-tuile libelle="Entré" icone="south_west" [valeur]="r.entrees" unite="F" />
          <gs-tuile libelle="Sorti" icone="north_east" [valeur]="r.sorties" unite="F" />
          <gs-tuile [libelle]="enCours() ? 'Reste aujourd’hui' : 'À la fin du mois'" [valeur]="r.soldeFin" unite="F" [ton]="r.soldeFin < 0 ? 'danger' : 'normal'" />
        </div>
        @if (r.lignes.length) {
          <div class="carte overflow-x-auto">
            <table class="w-full text-sm">
              <thead>
                <tr style="color: var(--gs-encre-3)">
                  <th class="px-4 py-3 text-left font-medium">Jour</th>
                  <th class="px-3 py-3 text-left font-medium">Mouvement</th>
                  <th class="px-3 py-3 text-right font-medium">Montant</th>
                  <th class="hidden px-3 py-3 text-right font-medium sm:table-cell">Reste</th>
                  <th class="px-2 py-3"><span class="sr-only">Actions</span></th>
                </tr>
              </thead>
              <tbody>
                @for (l of r.lignes; track $index) {
                  <tr class="border-t" style="border-color: var(--gs-trait)">
                    <td class="whitespace-nowrap px-4 py-3">{{ jour(l.jour) }}</td>
                    <td class="px-3 py-3"><span class="font-medium">{{ nature[l.nature] ?? l.nature }}</span>
                      <span class="block text-xs" style="color: var(--gs-encre-3)">{{ l.libelle }}</span></td>
                    <td class="nombre whitespace-nowrap px-3 py-3 text-right font-medium" [style.color]="l.montant > 0 ? 'var(--gs-ok)' : null">{{ l.montant > 0 ? '+' : '' }}{{ l.montant | number }} F
                      <span class="block text-xs font-normal sm:hidden" style="color: var(--gs-encre-3)">reste {{ l.solde | number }} F</span></td>
                    <td class="nombre hidden whitespace-nowrap px-3 py-3 text-right sm:table-cell">{{ l.solde | number }} F</td>
                    <td class="whitespace-nowrap px-2 py-1 text-right">
                      @if (l.idOperation) {
                        @if (aRetirer() === l.idOperation) {
                          <button mat-flat-button (click)="retirer(l.idOperation)">Retirer</button>
                          <button mat-button (click)="aRetirer.set(null)">Garder</button>
                        } @else {
                          <button mat-icon-button (click)="aRetirer.set(l.idOperation)" [attr.aria-label]="'Retirer : ' + (l.libelle ?? nature[l.nature])"><mat-icon>delete</mat-icon></button>
                        }
                      }
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
          <p class="mt-3 text-sm" style="color: var(--gs-encre-3)">Une vente, une dépense, un salaire ou une facture fournisseur se corrige sur son propre écran : le solde suit.</p>
        } @else {
          <gs-etat-vide icone="receipt_long" titre="Rien ce mois-ci" texte="Aucun argent n’est entré ni sorti de ce compte pendant ce mois." />
        }
      } @else if (!erreur()) {
        <div class="squelette h-48"></div>
      }
    </div>
  `,
})
export class ReleveCompte implements OnInit {
  private readonly service = inject(Tresorerie);
  private readonly id = Number(inject(ActivatedRoute).snapshot.paramMap.get('id'));

  protected readonly nature = LIBELLE_NATURE;
  protected readonly jour = jourLisible;
  protected readonly aujourdhui = iso(new Date());
  protected readonly mois = signal(this.aujourdhui.slice(0, 7));
  protected readonly releve = signal<Releve | null>(null);
  protected readonly erreur = signal<string | null>(null);
  protected readonly aRetirer = signal<number | null>(null);

  ngOnInit(): void {
    this.charger();
  }

  protected enCours(): boolean {
    return this.aujourdhui.startsWith(this.mois());
  }

  protected changerMois(mois: string): void {
    if (mois) {
      this.mois.set(mois);
      this.charger();
    }
  }

  protected retirer(id: number): void {
    this.aRetirer.set(null);
    this.service.retirerOperation(id).subscribe({
      next: () => this.charger(),
      error: (echec: unknown) => this.erreur.set(messageDErreur(echec, 'L’opération n’a pas pu être retirée.')),
    });
  }

  private charger(): void {
    const [an, m] = this.mois().split('-').map(Number);
    this.erreur.set(null);
    this.service.releve(this.id, `${this.mois()}-01`, iso(new Date(an, m, 0))).subscribe({
      next: (r) => this.releve.set(r),
      error: (echec: unknown) => this.erreur.set(messageDErreur(echec, 'Le détail du compte n’a pas pu être chargé.')),
    });
  }
}
