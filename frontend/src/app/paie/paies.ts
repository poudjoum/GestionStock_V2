import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { EnTetePage, EtatVide, Section, Statut } from '../design';
import { messageDErreur } from '../noyau/erreurs';
import { iso } from '../rapports/periodes';
import { Paie, Periode, nomDuMois } from './paie.service';

/** Les paies du commerce, mois par mois, et de quoi preparer la suivante. */
@Component({
  selector: 'app-paies',
  imports: [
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
    Statut,
  ],
  template: `
    <div class="page">
      <gs-en-tete-page titre="Paie" sousTitre="Préparez le mois, relisez, validez, puis notez les versements.">
        <a mat-stroked-button routerLink="/paie/reglages"><mat-icon>settings</mat-icon> Réglages</a>
      </gs-en-tete-page>

      @if (erreur(); as m) {
        <p class="message-erreur mb-4" role="alert"><mat-icon aria-hidden="true">error_outline</mat-icon><span>{{ m }}</span></p>
      }

      @if (periodes(); as liste) {
        @if (brouillon(); as b) {
          <gs-section class="mb-4" [titre]="'La paie de ' + mois(b.mois) + ' est en préparation'"
                      description="Un seul brouillon à la fois : validez-le avant de préparer un autre mois.">
            <a mat-flat-button [routerLink]="['/paie', b.id]">Continuer</a>
          </gs-section>
        } @else {
          <gs-section class="mb-4" titre="Préparer un mois" description="Les bulletins se calculent à partir des salaires, des absences et des avances déjà saisis.">
            <div class="flex flex-wrap items-center gap-3">
              <mat-form-field appearance="outline" subscriptSizing="dynamic">
                <mat-label>Mois</mat-label>
                <input matInput type="month" [max]="moisCourant" [(ngModel)]="choisi" />
              </mat-form-field>
              <button mat-flat-button [disabled]="envoi() || !choisi" (click)="preparer()">{{ envoi() ? 'Calcul…' : 'Préparer la paie' }}</button>
            </div>
          </gs-section>
        }

        @if (liste.length) {
          <div class="carte overflow-x-auto">
            <table class="w-full text-sm">
              <thead>
                <tr style="color: var(--gs-encre-3)">
                  <th class="px-4 py-3 text-left font-medium">Mois</th>
                  <th class="px-3 py-3 text-right font-medium">Bulletins</th>
                  <th class="px-3 py-3 text-right font-medium">Net à payer</th>
                  <th class="px-3 py-3 text-right font-medium">Coût pour le commerce</th>
                  <th class="px-4 py-3 text-left font-medium">État</th>
                </tr>
              </thead>
              <tbody>
                @for (p of liste; track p.id) {
                  <tr class="cursor-pointer border-t hover:opacity-80" style="border-color: var(--gs-trait)" (click)="ouvrir(p)">
                    <td class="px-4 py-3"><a class="font-medium capitalize" style="color: inherit" [routerLink]="['/paie', p.id]" (click)="$event.stopPropagation()">{{ mois(p.mois) }}</a></td>
                    <td class="nombre px-3 py-3 text-right">{{ p.bulletins }}</td>
                    <td class="nombre px-3 py-3 text-right font-medium">{{ p.net | number }} F</td>
                    <td class="nombre px-3 py-3 text-right">{{ p.cout | number }} F</td>
                    <td class="px-4 py-3">
                      @if (p.statut === 'BROUILLON') {
                        <gs-statut ton="neutre" icone="edit">Brouillon</gs-statut>
                      } @else if (p.verses === p.bulletins) {
                        <gs-statut ton="ok" icone="check">Versée</gs-statut>
                      } @else {
                        <gs-statut ton="alerte" icone="hourglass_bottom">{{ p.verses }} versé(s) sur {{ p.bulletins }}</gs-statut>
                      }
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        } @else {
          <gs-etat-vide icone="payments" titre="Aucune paie pour l’instant"
                        texte="Créez d’abord les dossiers des employés et leur salaire, puis préparez un mois." >
            <a mat-stroked-button routerLink="/personnel">Voir les employés</a>
          </gs-etat-vide>
        }
      } @else if (!erreur()) {
        <div class="squelette h-48"></div>
      }
    </div>
  `,
})
export class Paies implements OnInit {
  private readonly service = inject(Paie);
  private readonly router = inject(Router);

  protected readonly mois = nomDuMois;
  protected readonly moisCourant = iso(new Date()).slice(0, 7);
  protected readonly periodes = signal<Periode[] | null>(null);
  protected readonly erreur = signal<string | null>(null);
  protected readonly envoi = signal(false);
  protected readonly brouillon = computed(() => this.periodes()?.find((p) => p.statut === 'BROUILLON'));
  protected choisi = '';

  ngOnInit(): void {
    this.service.periodes().subscribe({
      next: (liste) => {
        this.choisi = moisSuivant(liste[0]?.mois, this.moisCourant);
        this.periodes.set(liste);
      },
      error: (echec: unknown) => this.erreur.set(messageDErreur(echec, 'Les paies n’ont pas pu être chargées.')),
    });
  }

  protected ouvrir(p: Periode): void {
    void this.router.navigate(['/paie', p.id]);
  }

  protected preparer(): void {
    this.envoi.set(true);
    this.erreur.set(null);
    this.service.preparer(this.choisi).subscribe({
      next: (d) => void this.router.navigate(['/paie', d.periode.id]),
      error: (echec: unknown) => {
        this.envoi.set(false);
        this.erreur.set(messageDErreur(echec, 'La paie n’a pas pu être préparée.'));
      },
    });
  }
}

/** Le mois a proposer : celui qui suit la derniere paie, sans depasser le mois en cours. */
export function moisSuivant(dernier: string | undefined, courant: string): string {
  if (!dernier) {
    return courant;
  }
  const [an, mois] = dernier.split('-').map(Number);
  const suivant = mois === 12 ? `${an + 1}-01` : `${an}-${String(mois + 1).padStart(2, '0')}`;
  return suivant > courant ? '' : suivant;
}
