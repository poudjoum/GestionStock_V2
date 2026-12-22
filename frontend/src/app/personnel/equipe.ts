import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Observable, forkJoin } from 'rxjs';
import { EnTetePage, EtatVide, Section } from '../design';
import { messageDErreur } from '../noyau/erreurs';
import { LIBELLE_DES_ROLES } from '../noyau/roles';
import { Employe, Membre, Personnel, nomDuMembre } from './personnel.service';

/**
 * L'equipe qui etait la avant la RH : chacun a un compte, personne n'a de dossier.
 *
 * Trois reponses par personne : creer son dossier a partir du compte, dire lequel est deja le sien,
 * ou dire qu'elle n'est pas employee.
 */
@Component({
  selector: 'app-equipe-sans-dossier',
  imports: [
    FormsModule,
    NgTemplateOutlet,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatSelectModule,
    EnTetePage,
    EtatVide,
    Section,
  ],
  template: `
    <ng-template #identite let-m>
      <span class="min-w-0 flex-1 basis-60">
        <span class="block font-medium">{{ nom(m) }}</span>
        <span class="block text-sm" style="color: var(--gs-encre-2)">
          {{ roles(m) }} · compte « {{ m.compte }} »@if (m.telephone) { · {{ m.telephone }} }
        </span>
      </span>
    </ng-template>

    <div class="page">
      <a mat-button class="!-ml-2" routerLink="/personnel"><mat-icon>arrow_back</mat-icon> Employés</a>
      <gs-en-tete-page
        titre="Reprendre l’équipe"
        sousTitre="Ces personnes ont un compte, mais pas de dossier d’employé. Leur compte et leur mot de passe ne changent pas."
      />

      @if (erreur(); as m) {
        <p class="message-erreur" role="alert"><mat-icon aria-hidden="true">error_outline</mat-icon><span>{{ m }}</span></p>
      }
      @if (chargement()) {
        <div class="grid gap-2">@for (i of [1, 2, 3]; track i) { <div class="squelette h-20"></div> }</div>
      } @else {
        @if (aReprendre().length) {
          <ul class="m-0 grid list-none gap-2 p-0">
            @for (m of aReprendre(); track m.idUtilisateur) {
              <li class="carte grid gap-3 p-4">
                <div class="flex flex-wrap items-center gap-3">
                  <ng-container [ngTemplateOutlet]="identite" [ngTemplateOutletContext]="{ $implicit: m }" />
                  @if (!m.idEmployeProbable) {
                    <a mat-flat-button routerLink="/personnel/nouveau" [queryParams]="{ compte: m.idUtilisateur }">Créer son dossier</a>
                  }
                </div>
                @if (probable(m); as e) {
                  <div class="flex flex-wrap items-center gap-2">
                    <span class="min-w-0 flex-1 basis-60 text-sm">Le dossier {{ e.matricule }}, {{ e.nom }} {{ e.prenoms }}, semble être le sien.</span>
                    <button mat-flat-button [disabled]="envoi()" (click)="relier(m, e.id)">Oui, c’est le sien</button>
                    <a mat-button class="max-sm:-ml-3" routerLink="/personnel/nouveau" [queryParams]="{ compte: m.idUtilisateur }">Non, créer un dossier</a>
                  </div>
                }
                <div class="-ml-3 flex flex-wrap items-center gap-x-2">
                  @if (sansCompte().length && !m.idEmployeProbable) {
                    @if (choixPour() === m.idUtilisateur) {
                      <mat-form-field appearance="outline" subscriptSizing="dynamic" class="ml-3">
                        <mat-label>Son dossier</mat-label>
                        <mat-select [ngModel]="null" (ngModelChange)="relier(m, $event)" [disabled]="envoi()">
                          @for (e of sansCompte(); track e.id) {
                            <mat-option [value]="e.id">{{ e.matricule }} — {{ e.nom }} {{ e.prenoms }}</mat-option>
                          }
                        </mat-select>
                      </mat-form-field>
                      <button mat-button (click)="choixPour.set(null)">Annuler</button>
                    } @else {
                      <button mat-button (click)="choixPour.set(m.idUtilisateur)">Son dossier existe déjà</button>
                    }
                  }
                  <button mat-button [disabled]="envoi()" (click)="ecarter(m, true)">Ce n’est pas un employé</button>
                </div>
              </li>
            }
          </ul>
        } @else if (!erreur()) {
          <gs-etat-vide icone="task_alt" titre="Toute l’équipe est à jour" texte="Chaque compte ouvert a son dossier d’employé, ou a été écarté." />
        }

        @if (ecartes().length) {
          <gs-section class="mt-4 block" titre="Pas des employés" description="Ils gardent leur compte. La paie ne les compte pas.">
            <ul class="m-0 list-none p-0">
              @for (m of ecartes(); track m.idUtilisateur) {
                <li class="flex flex-wrap items-center gap-3 border-b py-2 last:border-0" style="border-color: var(--gs-trait)">
                  <ng-container [ngTemplateOutlet]="identite" [ngTemplateOutletContext]="{ $implicit: m }" />
                  <button mat-button [disabled]="envoi()" (click)="ecarter(m, false)">Remettre dans la liste</button>
                </li>
              }
            </ul>
          </gs-section>
        }
      }
    </div>
  `,
})
export class EquipeSansDossier implements OnInit {
  private readonly service = inject(Personnel);
  private readonly snack = inject(MatSnackBar);

  protected readonly nom = nomDuMembre;
  private readonly membres = signal<Membre[]>([]);
  protected readonly sansCompte = signal<Employe[]>([]);
  protected readonly aReprendre = computed(() => this.membres().filter((m) => !m.ecarte));
  protected readonly ecartes = computed(() => this.membres().filter((m) => m.ecarte));
  protected readonly choixPour = signal<number | null>(null);
  protected readonly chargement = signal(true);
  protected readonly envoi = signal(false);
  protected readonly erreur = signal<string | null>(null);

  ngOnInit(): void {
    this.charger();
  }

  protected roles(m: Membre): string {
    return m.roles.map((r) => LIBELLE_DES_ROLES[r]).join(', ') || 'Sans rôle';
  }

  /** Nul aussi quand le dossier ressemblant est celui d'un employe parti : on ne le propose pas. */
  protected probable(m: Membre): Employe | null {
    return this.sansCompte().find((e) => e.id === m.idEmployeProbable) ?? null;
  }

  protected relier(m: Membre, idEmploye: number | null): void {
    if (idEmploye) {
      this.envoyer(this.service.relier(idEmploye, m.idUtilisateur), `Le dossier de ${nomDuMembre(m)} est relié à son compte.`);
    }
  }

  protected ecarter(m: Membre, ecarte: boolean): void {
    this.envoyer(this.service.ecarter(m.idUtilisateur, ecarte), ecarte ? 'Mis à part.' : 'Remis dans la liste.');
  }

  private charger(): void {
    forkJoin([this.service.equipeSansDossier(), this.service.employes()]).subscribe({
      next: ([membres, employes]) => {
        const libres = employes.filter((e) => e.idUtilisateur === null);
        this.sansCompte.set(libres);
        this.membres.set(
          membres.map((m) => ({
            ...m,
            idEmployeProbable: libres.some((e) => e.id === m.idEmployeProbable) ? m.idEmployeProbable : null,
          })),
        );
        this.chargement.set(false);
      },
      error: (echec: unknown) => {
        this.erreur.set(messageDErreur(echec, 'L’équipe n’a pas pu être lue.'));
        this.chargement.set(false);
      },
    });
  }

  private envoyer(appel: Observable<unknown>, message: string): void {
    this.envoi.set(true);
    this.erreur.set(null);
    appel.subscribe({
      next: () => {
        this.envoi.set(false);
        this.choixPour.set(null);
        this.snack.open(message, 'Fermer', { duration: 3000 });
        this.charger();
      },
      error: (echec: unknown) => {
        this.envoi.set(false);
        this.erreur.set(messageDErreur(echec, 'L’enregistrement a échoué.'));
      },
    });
  }
}
