import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { EnTetePage, Section } from '../design';
import { messageDErreur } from '../noyau/erreurs';
import { ouNul } from '../personnel/personnel.service';
import { Paie, ReglagesPaie } from './paie.service';

/** Ce qui depend du commerce dans sa paie. Les taux de la loi, eux, sont tenus par l'editeur. */
@Component({
  selector: 'app-reglages-paie',
  imports: [
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    EnTetePage,
    Section,
  ],
  template: `
    <div class="page">
      <a mat-button class="!-ml-2" routerLink="/paie"><mat-icon>arrow_back</mat-icon> Paies</a>
      <gs-en-tete-page titre="Réglages de la paie" sousTitre="Votre immatriculation et vos usages. Les taux légaux sont tenus à jour pour vous." />
      @if (reglages(); as r) {
        <gs-section titre="CNPS et congés">
          <div class="grid items-start gap-3 sm:grid-cols-2">
            <mat-form-field appearance="outline" subscriptSizing="dynamic">
              <mat-label>N° d’employeur à la CNPS</mat-label>
              <input matInput maxlength="30" [(ngModel)]="r.numeroEmployeur" />
              <mat-hint>Imprimé sur chaque bulletin</mat-hint>
            </mat-form-field>
            <mat-form-field appearance="outline" subscriptSizing="dynamic">
              <mat-label>Régime</mat-label>
              <mat-select [(ngModel)]="r.regimeCnps">
                <mat-option value="GENERAL">Général (commerce, services)</mat-option>
                <mat-option value="AGRICOLE">Agricole</mat-option>
                <mat-option value="ENSEIGNEMENT">Enseignement privé</mat-option>
              </mat-select>
            </mat-form-field>
            <mat-form-field appearance="outline" subscriptSizing="dynamic">
              <mat-label>Groupe de risque</mat-label>
              <mat-select [(ngModel)]="r.groupeRisque">
                <mat-option value="A">A — risque faible (commerce)</mat-option>
                <mat-option value="B">B — risque moyen</mat-option>
                <mat-option value="C">C — risque élevé</mat-option>
              </mat-select>
              <mat-hint>Écrit sur votre notification de la CNPS</mat-hint>
            </mat-form-field>
            <mat-form-field appearance="outline" subscriptSizing="dynamic">
              <mat-label>Congés acquis par mois</mat-label>
              <input matInput type="number" min="1.5" max="5" step="0.25" [(ngModel)]="r.joursCongeParMois" />
              <mat-hint>1,5 jour au minimum ; votre convention peut donner plus</mat-hint>
            </mat-form-field>
          </div>
          <mat-checkbox class="mt-3" [(ngModel)]="r.primeAnciennete">Prime d’ancienneté : 4 % après deux ans, puis 2 % par an</mat-checkbox>
          @if (erreur(); as m) {
            <p class="message-erreur mt-3" role="alert"><mat-icon aria-hidden="true">error_outline</mat-icon><span>{{ m }}</span></p>
          }
          <div class="mt-4"><button mat-flat-button [disabled]="envoi()" (click)="enregistrer()">Enregistrer</button></div>
        </gs-section>
      } @else if (erreur(); as m) {
        <p class="message-erreur" role="alert"><mat-icon aria-hidden="true">error_outline</mat-icon><span>{{ m }}</span></p>
      }
    </div>
  `,
})
export class ReglagesPaieEcran implements OnInit {
  private readonly service = inject(Paie);
  private readonly snack = inject(MatSnackBar);

  protected readonly erreur = signal<string | null>(null);
  protected readonly envoi = signal(true);
  protected readonly reglages = signal<ReglagesPaie | null>(null);

  ngOnInit(): void {
    this.service.reglages().subscribe({
      next: (r) => {
        this.reglages.set(r);
        this.envoi.set(false);
      },
      error: (echec: unknown) => this.erreur.set(messageDErreur(echec, 'Les réglages n’ont pas pu être lus.')),
    });
  }

  protected enregistrer(): void {
    const saisis = this.reglages();
    if (!saisis) {
      return;
    }
    this.envoi.set(true);
    this.erreur.set(null);
    this.service.regler({ ...saisis, numeroEmployeur: ouNul(saisis.numeroEmployeur) }).subscribe({
      next: (r) => {
        this.reglages.set(r);
        this.envoi.set(false);
        this.snack.open('Réglages enregistrés. Recalculez la paie en brouillon pour les appliquer.', 'Fermer', { duration: 5000 });
      },
      error: (echec: unknown) => {
        this.envoi.set(false);
        this.erreur.set(messageDErreur(echec, 'Les réglages n’ont pas pu être enregistrés.'));
      },
    });
  }
}
