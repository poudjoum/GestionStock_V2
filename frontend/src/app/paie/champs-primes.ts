import { Component, input } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { Prime } from './paie.service';

/** Une liste de primes a saisir. Elle ecrit dans le tableau qu'on lui donne : la page l'enregistre. */
@Component({
  selector: 'app-champs-primes',
  imports: [FormsModule, MatButtonModule, MatCheckboxModule, MatFormFieldModule, MatIconModule, MatInputModule],
  template: `
    @for (p of primes(); track p) {
      <div class="mb-3 rounded-lg border p-3" style="border-color: var(--gs-trait)">
        <div class="flex items-center gap-2">
          <mat-form-field appearance="outline" subscriptSizing="dynamic" class="flex-[2]">
            <mat-label>Prime</mat-label>
            <input matInput maxlength="80" [(ngModel)]="p.libelle" placeholder="Rendement" />
          </mat-form-field>
          <mat-form-field appearance="outline" subscriptSizing="dynamic" class="flex-1">
            <mat-label>Montant</mat-label>
            <input matInput type="number" min="1" step="1" [(ngModel)]="p.montant" />
            <span matTextSuffix>F</span>
          </mat-form-field>
          <button mat-icon-button (click)="primes().splice($index, 1)" aria-label="Retirer cette prime"><mat-icon>close</mat-icon></button>
        </div>
        <mat-checkbox [(ngModel)]="p.imposable">Imposable et cotisée</mat-checkbox>
        @if (p.imposable && mensuelles()) {
          <mat-checkbox [(ngModel)]="p.lieeAuTravail">Compte dans l’heure supplémentaire</mat-checkbox>
        }
      </div>
    }
    <button mat-stroked-button (click)="ajouter()"><mat-icon>add</mat-icon> Ajouter une prime</button>
  `,
})
export class ChampsPrimes {
  readonly primes = input.required<Prime[]>();
  readonly mensuelles = input(false);

  protected ajouter(): void {
    this.primes().push({ libelle: '', montant: null, imposable: true, lieeAuTravail: false });
  }
}
