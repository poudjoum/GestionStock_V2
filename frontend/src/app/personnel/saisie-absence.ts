import { Component, computed, inject, input, output, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { messageDErreur } from '../noyau/erreurs';
import { Conge, Employe, LIBELLE_CONGE, Personnel, TypeConge, ouNul } from './personnel.service';

/** Ce que le commerce paie d'ordinaire ; la case reste a la main de celui qui saisit. */
const PAYE: Record<TypeConge, boolean> = {
  ANNUEL: true,
  MATERNITE: false,
  MALADIE: true,
  ACCIDENT: false,
  PERMISSION: true,
  SANS_SOLDE: false,
  INJUSTIFIEE: false,
};

/** Noter un conge ou une absence, pour un employe donne ou a choisir dans une liste. */
@Component({
  selector: 'app-saisie-absence',
  imports: [
    DecimalPipe,
    FormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
  ],
  template: `
    <div class="grid gap-3">
      @if (employes().length > 1) {
        <mat-form-field appearance="outline" subscriptSizing="dynamic">
          <mat-label>Employé</mat-label>
          <mat-select [ngModel]="idEmploye()" (ngModelChange)="choisi.set($event)">
            @for (e of employes(); track e.id) {
              <mat-option [value]="e.id">{{ e.nom }} {{ e.prenoms }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
      }
      <mat-form-field appearance="outline" subscriptSizing="dynamic">
        <mat-label>Type d’absence</mat-label>
        <mat-select [ngModel]="type()" (ngModelChange)="changerType($event)">
          @for (t of types; track t) {
            <mat-option [value]="t">{{ libelles[t] }}</mat-option>
          }
        </mat-select>
        @if (type() === 'MATERNITE') {
          <mat-hint>14 semaines, indemnisées par la CNPS</mat-hint>
        }
      </mat-form-field>
      <div class="grid grid-cols-2 gap-3">
        <mat-form-field appearance="outline" subscriptSizing="dynamic">
          <mat-label>Premier jour</mat-label>
          <input matInput type="date" [ngModel]="debut()" (ngModelChange)="debut.set($event); compter()" />
        </mat-form-field>
        <mat-form-field appearance="outline" subscriptSizing="dynamic">
          <mat-label>Dernier jour</mat-label>
          <input matInput type="date" [ngModel]="fin()" (ngModelChange)="fin.set($event); compter()" />
        </mat-form-field>
      </div>
      <mat-form-field appearance="outline" subscriptSizing="dynamic">
        <mat-label>Jours ouvrables</mat-label>
        <input matInput type="number" min="0" step="0.5" [ngModel]="jours()" (ngModelChange)="jours.set($event)" />
        <mat-hint>Dimanches et jours fériés fixes déduits. Corrigez pour une fête musulmane.</mat-hint>
      </mat-form-field>
      @if (type() === 'ANNUEL' && employe(); as e) {
        <p class="m-0 text-sm" style="color: var(--gs-encre-2)">
          Il reste {{ e.conges.solde | number: '1.0-1' }} jour(s) à {{ e.prenoms || e.nom }}.
          @if ((jours() ?? 0) > e.conges.solde) {
            <strong style="color: var(--gs-alerte)">Ce congé dépasse le solde.</strong>
          }
        </p>
      }
      <mat-checkbox [ngModel]="paye()" (ngModelChange)="paye.set($event)">Payé par le commerce</mat-checkbox>
      <mat-form-field appearance="outline" subscriptSizing="dynamic">
        <mat-label>Motif</mat-label>
        <input matInput maxlength="300" [ngModel]="motif()" (ngModelChange)="motif.set($event)" />
      </mat-form-field>
      @if (erreur(); as m) {
        <p class="message-erreur" role="alert"><mat-icon aria-hidden="true">error_outline</mat-icon><span>{{ m }}</span></p>
      }
      <button mat-flat-button class="!h-12" [disabled]="!complet() || envoi()" (click)="enregistrer()">
        {{ envoi() ? 'Enregistrement…' : 'Noter l’absence' }}
      </button>
    </div>
  `,
})
export class SaisieAbsence {
  private readonly service = inject(Personnel);

  readonly employes = input.required<Employe[]>();
  readonly notee = output<Conge>();

  protected readonly libelles = LIBELLE_CONGE;
  protected readonly types = Object.keys(LIBELLE_CONGE) as TypeConge[];
  protected readonly choisi = signal<number | null>(null);
  protected readonly type = signal<TypeConge>('ANNUEL');
  protected readonly debut = signal('');
  protected readonly fin = signal('');
  protected readonly jours = signal<number | null>(null);
  protected readonly paye = signal(true);
  protected readonly motif = signal('');
  protected readonly envoi = signal(false);
  protected readonly erreur = signal<string | null>(null);

  protected readonly idEmploye = computed(() =>
    this.employes().length === 1 ? this.employes()[0].id : this.choisi(),
  );
  protected readonly employe = computed(() => this.employes().find((e) => e.id === this.idEmploye()));
  protected readonly complet = computed(
    () => !!this.idEmploye() && !!this.debut() && !!this.fin() && this.fin() >= this.debut(),
  );

  protected changerType(type: TypeConge): void {
    this.type.set(type);
    this.paye.set(PAYE[type]);
  }

  protected compter(): void {
    if (!this.debut() || !this.fin() || this.fin() < this.debut()) {
      return;
    }
    const [debut, fin] = [this.debut(), this.fin()];
    this.service.joursOuvrables(debut, fin).subscribe({
      next: (r) => {
        // Les dates ont pu changer pendant l'aller-retour.
        if (this.debut() === debut && this.fin() === fin) {
          this.jours.set(r.jours);
        }
      },
      error: () => this.jours.set(null),
    });
  }

  protected enregistrer(): void {
    const id = this.idEmploye();
    if (!id || this.envoi()) {
      return;
    }
    this.envoi.set(true);
    this.erreur.set(null);
    this.service
      .absenter(id, {
        type: this.type(),
        debut: this.debut(),
        fin: this.fin(),
        jours: this.jours(),
        paye: this.paye(),
        motif: ouNul(this.motif()),
      })
      .subscribe({
        next: (conge) => {
          this.envoi.set(false);
          this.debut.set('');
          this.fin.set('');
          this.jours.set(null);
          this.motif.set('');
          this.notee.emit(conge);
        },
        error: (echec: unknown) => {
          this.envoi.set(false);
          this.erreur.set(messageDErreur(echec, 'L’absence n’a pas pu être notée.'));
        },
      });
  }
}
