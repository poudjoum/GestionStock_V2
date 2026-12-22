import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { EnTetePage, Section } from '../design';
import { messageDErreur } from '../noyau/erreurs';
import { Bareme, Paie, Palier, nomDuMois } from '../paie/paie.service';
import { ouNul } from '../personnel/personnel.service';
import { iso } from '../rapports/periodes';

type Unite = '%' | 'F' | 'ans';

const GROUPES: { titre: string; description?: string; champs: [string, string, Unite][] }[] = [
  {
    titre: 'CNPS',
    champs: [
      ['pensionSalarie', 'Pension, part salarié', '%'],
      ['pensionEmployeur', 'Pension, part employeur', '%'],
      ['plafondCnps', 'Plafond mensuel', 'F'],
      ['familleGeneral', 'Famille, régime général', '%'],
      ['familleAgricole', 'Famille, agricole', '%'],
      ['familleEnseignement', 'Famille, enseignement', '%'],
      ['risqueA', 'Accidents, groupe A', '%'],
      ['risqueB', 'Accidents, groupe B', '%'],
      ['risqueC', 'Accidents, groupe C', '%'],
    ],
  },
  {
    titre: 'Impôts et taxes',
    champs: [
      ['seuilImposition', 'Seuil d’imposition mensuel', 'F'],
      ['fraisProfessionnels', 'Frais professionnels', '%'],
      ['plafondFraisProfessionnels', 'Frais professionnels, plafond annuel', 'F'],
      ['deductionAnnuelle', 'Abattement annuel', 'F'],
      ['cac', 'Centimes additionnels', '%'],
      ['cfcSalarie', 'Crédit foncier, salarié', '%'],
      ['cfcEmployeur', 'Crédit foncier, employeur', '%'],
      ['fne', 'Fonds national de l’emploi', '%'],
    ],
  },
  {
    titre: 'Travail',
    champs: [
      ['smig', 'SMIG mensuel', 'F'],
      ['hsJour1', 'Heures sup., 8 premières', '%'],
      ['hsJour2', 'Heures sup., 8 suivantes', '%'],
      ['hsJour3', 'Heures sup., au-delà', '%'],
      ['hsDimanche', 'Heures sup., dimanche', '%'],
      ['hsNuit', 'Heures sup., nuit', '%'],
      ['ancienneteAPartirDe', 'Ancienneté, à partir de', 'ans'],
      ['anciennetePremierTaux', 'Ancienneté, premier taux', '%'],
      ['ancienneteParAnnee', 'Ancienneté, par année de plus', '%'],
    ],
  },
  {
    titre: 'Avantages en nature',
    description: 'En pour cent du salaire imposable.',
    champs: [
      ['avantageLogement', 'Logement', '%'],
      ['avantageElectricite', 'Électricité', '%'],
      ['avantageEau', 'Eau', '%'],
      ['avantageNourriture', 'Nourriture', '%'],
      ['avantageTelephone', 'Téléphone', '%'],
      ['avantageCarburant', 'Carburant', '%'],
      ['avantageGardiennage', 'Gardiennage', '%'],
      ['avantageInternet', 'Internet', '%'],
      ['avantageDomestique', 'Par domestique', '%'],
      ['avantageVehicule', 'Par véhicule', '%'],
    ],
  },
];

const GRILLES: { cle: string; titre: string; borne: string; valeur: string }[] = [
  { cle: 'irpp', titre: 'IRPP', borne: 'Revenu annuel jusqu’à', valeur: 'Taux %' },
  { cle: 'redevance', titre: 'Redevance audiovisuelle', borne: 'Brut mensuel jusqu’à', valeur: 'F par mois' },
  { cle: 'developpementLocal', titre: 'Taxe de développement local', borne: 'Salaire de base jusqu’à', valeur: 'F par an' },
  { cle: 'partSaisissable', titre: 'Part saisissable', borne: 'Salaire jusqu’à', valeur: 'Taux %' },
];

/**
 * Le bareme legal de la paie, commun a tous les commerces. L'editeur en enregistre un nouveau quand
 * une loi de finances le change ; les bulletins deja valides gardent le leur.
 */
@Component({
  selector: 'app-bareme-paie',
  imports: [FormsModule, MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule, EnTetePage, Section],
  template: `
    <div class="page">
      <gs-en-tete-page titre="Barème de paie" sousTitre="Les taux légaux du Cameroun, appliqués à tous les commerces qui ont l’option RH et paie." />
      @if (bareme(); as b) {
        <gs-section class="mb-4" titre="Prise d’effet"
                    [description]="connus().length ? 'Barèmes enregistrés : ' + connus().join(', ') : 'Le barème livré avec l’application est en vigueur.'">
          <div class="flex flex-wrap items-center gap-3">
            <mat-form-field appearance="outline" subscriptSizing="dynamic">
              <mat-label>S’applique à partir de</mat-label>
              <input matInput type="month" [(ngModel)]="mois" />
            </mat-form-field>
            <mat-form-field appearance="outline" subscriptSizing="dynamic" class="min-w-64 flex-1">
              <mat-label>Note</mat-label>
              <input matInput maxlength="300" [(ngModel)]="note" placeholder="Loi de finances 2027" />
            </mat-form-field>
            <button mat-flat-button [disabled]="envoi() || !mois" (click)="enregistrer()">Enregistrer ce barème</button>
          </div>
          @if (erreur(); as m) {
            <p class="message-erreur mt-3" role="alert"><mat-icon aria-hidden="true">error_outline</mat-icon><span>{{ m }}</span></p>
          }
        </gs-section>

        <div class="grid items-start gap-4 2xl:grid-cols-2">
          @for (g of groupes; track g.titre) {
            <gs-section [titre]="g.titre" [description]="g.description ?? null">
              <div class="grid items-start gap-3 sm:grid-cols-2">
                @for (c of g.champs; track c[0]) {
                  <mat-form-field appearance="outline" subscriptSizing="dynamic">
                    <mat-label>{{ c[1] }}</mat-label>
                    <input matInput type="number" min="0" step="any" [(ngModel)]="b[c[0]]" />
                    <span matTextSuffix>{{ c[2] }}</span>
                  </mat-form-field>
                }
              </div>
            </gs-section>
          }
          @for (g of grilles; track g.cle) {
            <gs-section [titre]="g.titre" description="La dernière ligne n’a pas de borne.">
              @for (p of paliers(g.cle); track $index; let dernier = $last) {
                <div class="mb-2 flex items-center gap-2">
                  <mat-form-field appearance="outline" subscriptSizing="dynamic" class="flex-1">
                    <mat-label>{{ dernier ? 'Au-delà' : g.borne }}</mat-label>
                    <input matInput type="number" min="0" [(ngModel)]="p.jusqua" [disabled]="dernier" />
                  </mat-form-field>
                  <mat-form-field appearance="outline" subscriptSizing="dynamic" class="flex-1">
                    <mat-label>{{ g.valeur }}</mat-label>
                    <input matInput type="number" min="0" step="any" [(ngModel)]="p.valeur" />
                  </mat-form-field>
                  <button mat-icon-button [disabled]="dernier" (click)="paliers(g.cle).splice($index, 1)" aria-label="Retirer cette ligne"><mat-icon>close</mat-icon></button>
                </div>
              }
              <button mat-stroked-button (click)="ajouter(g.cle)"><mat-icon>add</mat-icon> Ajouter une ligne</button>
            </gs-section>
          }
        </div>
      } @else if (erreur(); as m) {
        <p class="message-erreur" role="alert"><mat-icon aria-hidden="true">error_outline</mat-icon><span>{{ m }}</span></p>
      }
    </div>
  `,
})
export class BaremePaieEcran implements OnInit {
  private readonly service = inject(Paie);
  private readonly snack = inject(MatSnackBar);

  protected readonly groupes = GROUPES;
  protected readonly grilles = GRILLES;
  protected readonly erreur = signal<string | null>(null);
  protected readonly envoi = signal(false);
  protected readonly connus = signal<string[]>([]);
  protected readonly bareme = signal<Bareme | null>(null);
  protected mois = iso(new Date()).slice(0, 7);
  protected note = '';

  ngOnInit(): void {
    this.service.bareme().subscribe({
      next: (d) => {
        this.bareme.set(d.bareme);
        this.connus.set(d.effets.map(nomDuMois));
      },
      error: (echec: unknown) => this.erreur.set(messageDErreur(echec, 'Le barème n’a pas pu être lu.')),
    });
  }

  protected paliers(cle: string): Palier[] {
    return (this.bareme()?.[cle] as Palier[]) ?? [];
  }

  /** Avant la derniere, qui reste celle sans borne. */
  protected ajouter(cle: string): void {
    const lignes = this.paliers(cle);
    lignes.splice(Math.max(lignes.length - 1, 0), 0, { jusqua: null, valeur: 0 });
  }

  protected enregistrer(): void {
    const bareme = this.bareme();
    if (!bareme) {
      return;
    }
    this.envoi.set(true);
    this.erreur.set(null);
    this.service.enregistrerBareme({ effetLe: `${this.mois}-01`, note: ouNul(this.note), bareme, effets: [] }).subscribe({
      next: (d) => {
        this.envoi.set(false);
        this.bareme.set(d.bareme);
        this.connus.set(d.effets.map(nomDuMois));
        this.snack.open(`Barème enregistré : il s’applique à partir de ${nomDuMois(d.effetLe!)}.`, 'Fermer', { duration: 5000 });
      },
      error: (echec: unknown) => {
        this.envoi.set(false);
        this.erreur.set(messageDErreur(echec, 'Le barème n’a pas pu être enregistré.'));
      },
    });
  }
}
