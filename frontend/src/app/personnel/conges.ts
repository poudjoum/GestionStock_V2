import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { EnTetePage, EtatVide, Section, Statut } from '../design';
import { messageDErreur } from '../noyau/erreurs';
import { Session } from '../noyau/session';
import { iso } from '../rapports/periodes';
import { SaisieAbsence } from './saisie-absence';
import { Conge, Employe, LIBELLE_CONGE, Personnel, jourLisible } from './personnel.service';

/** Qui est absent ce mois-ci, et ce qu'il reste de conges a chacun. */
@Component({
  selector: 'app-conges',
  imports: [DecimalPipe, MatButtonModule, MatIconModule, EnTetePage, EtatVide, Section, Statut, SaisieAbsence],
  template: `
    <div class="page">
      <gs-en-tete-page titre="Congés et absences" sousTitre="Les absences non payées se déduisent toutes seules de la paie du mois.">
        <div class="flex items-center" role="group" aria-label="Mois affiché">
          <button mat-icon-button (click)="changerDeMois(-1)" aria-label="Mois précédent"><mat-icon>chevron_left</mat-icon></button>
          <span class="min-w-36 text-center font-medium capitalize">{{ nomDuMois() }}</span>
          <button mat-icon-button (click)="changerDeMois(1)" aria-label="Mois suivant"><mat-icon>chevron_right</mat-icon></button>
        </div>
      </gs-en-tete-page>

      @if (erreur(); as m) {
        <p class="message-erreur" role="alert"><mat-icon aria-hidden="true">error_outline</mat-icon><span>{{ m }}</span></p>
      }
      <div class="grid items-start gap-4" [class]="peutEcrire() ? 'xl:grid-cols-[1fr_380px]' : ''">
        <div class="grid min-w-0 gap-4">
          <gs-section titre="Absences du mois">
            @if (absences().length) {
              <ul class="m-0 list-none p-0">
                @for (c of absences(); track c.id) {
                  <li class="flex flex-wrap items-center gap-x-3 gap-y-1 border-b py-2 last:border-0" style="border-color: var(--gs-trait)">
                    <span class="min-w-0 flex-1 basis-52">
                      <span class="block font-medium">{{ c.nomEmploye }}</span>
                      <span class="block text-sm" style="color: var(--gs-encre-2)">
                        {{ types[c.type] }} · du {{ jour(c.debut) }} au {{ jour(c.fin) }} · {{ c.jours | number: '1.0-1' }} j@if (c.motif) { · {{ c.motif }} }
                      </span>
                    </span>
                    <gs-statut [ton]="c.paye ? 'ok' : 'neutre'" [icone]="c.paye ? 'check' : 'money_off'">{{ c.paye ? 'Payée' : 'Non payée' }}</gs-statut>
                    @if (peutEcrire()) {
                      <button mat-button [disabled]="enCours()" (click)="annuler(c)">Annuler</button>
                    }
                  </li>
                }
              </ul>
            } @else if (!chargement()) {
              <gs-etat-vide icone="event_available" titre="Personne n’est absent ce mois-ci" />
            }
          </gs-section>

          <gs-section titre="Soldes de congés" description="En jours ouvrables, à ce jour. Les congés déjà posés sont déduits.">
            <div class="overflow-x-auto">
              <table class="w-full text-sm">
                <thead>
                  <tr style="color: var(--gs-encre-3)">
                    <th class="py-2 text-left font-medium">Employé</th>
                    <th class="px-2 py-2 text-right font-medium">Acquis</th>
                    <th class="px-2 py-2 text-right font-medium">Pris</th>
                    <th class="py-2 text-right font-medium">Reste</th>
                  </tr>
                </thead>
                <tbody>
                  @for (e of employes(); track e.id) {
                    <tr class="border-t" style="border-color: var(--gs-trait)">
                      <td class="py-2">{{ e.nom }} {{ e.prenoms }}
                        @if (e.conges.ouvertLe > aujourdhui) {
                          <span class="block text-xs" style="color: var(--gs-encre-3)">Départ possible à partir du {{ jour(e.conges.ouvertLe) }}</span>
                        }
                      </td>
                      <td class="nombre px-2 py-2 text-right">{{ e.conges.acquis | number: '1.0-1' }}</td>
                      <td class="nombre px-2 py-2 text-right">{{ e.conges.pris | number: '1.0-1' }}</td>
                      <td class="nombre py-2 text-right font-semibold">{{ e.conges.solde | number: '1.0-1' }}</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          </gs-section>
        </div>

        @if (peutEcrire() && employes().length) {
          <gs-section titre="Noter une absence">
            <app-saisie-absence [employes]="employes()" (notee)="charger()" />
          </gs-section>
        }
      </div>
    </div>
  `,
})
export class CongesEcran implements OnInit {
  private readonly service = inject(Personnel);
  private readonly session = inject(Session);
  private readonly snack = inject(MatSnackBar);

  protected readonly types = LIBELLE_CONGE;
  protected readonly jour = jourLisible;
  protected readonly aujourdhui = iso(new Date());
  protected readonly mois = signal(new Date(new Date().getFullYear(), new Date().getMonth(), 1));
  protected readonly absences = signal<Conge[]>([]);
  protected readonly employes = signal<Employe[]>([]);
  protected readonly chargement = signal(true);
  protected readonly enCours = signal(false);
  protected readonly erreur = signal<string | null>(null);
  protected readonly nomDuMois = computed(() =>
    this.mois().toLocaleDateString('fr-FR', { month: 'long', year: 'numeric' }),
  );
  protected readonly peutEcrire = computed(() =>
    this.session.roles().some((r) => r === 'ROLE_ADMIN' || r === 'ROLE_MANAGER'),
  );

  ngOnInit(): void {
    this.charger();
  }

  protected changerDeMois(pas: number): void {
    const m = this.mois();
    this.mois.set(new Date(m.getFullYear(), m.getMonth() + pas, 1));
    this.lireLesAbsences();
  }

  protected charger(): void {
    this.lireLesAbsences();
    this.service.employes().subscribe({
      next: (liste) => this.employes.set(liste),
      error: (echec: unknown) => this.erreur.set(messageDErreur(echec, 'Les employés n’ont pas pu être chargés.')),
    });
  }

  private lireLesAbsences(): void {
    const m = this.mois();
    this.chargement.set(true);
    this.erreur.set(null);
    this.service.conges(iso(m), iso(new Date(m.getFullYear(), m.getMonth() + 1, 0))).subscribe({
      next: (liste) => {
        if (m === this.mois()) {
          this.absences.set(liste);
          this.chargement.set(false);
        }
      },
      error: (echec: unknown) => {
        this.chargement.set(false);
        this.erreur.set(messageDErreur(echec, 'Les absences n’ont pas pu être chargées.'));
      },
    });
  }

  protected annuler(c: Conge): void {
    this.enCours.set(true);
    this.service.annulerAbsence(c.id).subscribe({
      next: () => {
        this.enCours.set(false);
        this.snack.open(`Absence de ${c.nomEmploye} annulée.`, 'Fermer', { duration: 3000 });
        this.charger();
      },
      error: (echec: unknown) => {
        this.enCours.set(false);
        this.erreur.set(messageDErreur(echec, 'L’absence n’a pas pu être annulée.'));
      },
    });
  }
}
