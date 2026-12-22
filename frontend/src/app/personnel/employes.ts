import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { EnTetePage, EtatVide, OptionSelecteur, Selecteur, Statut } from '../design';
import { messageDErreur } from '../noyau/erreurs';
import { Session } from '../noyau/session';
import { Employe, LIBELLE_CONTRAT, LIBELLE_SORTIE, Personnel, jourLisible } from './personnel.service';

/** Les employes du commerce, et ce que chaque dossier demande. */
@Component({
  selector: 'app-employes',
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
    Selecteur,
    Statut,
  ],
  template: `
    <div class="page">
      <gs-en-tete-page titre="Employés" sousTitre="Les dossiers du personnel : identité, contrat, congés. Ce ne sont pas les comptes pour se connecter.">
        @if (peutEcrire()) {
          <a mat-flat-button routerLink="/personnel/nouveau"><mat-icon>person_add</mat-icon> Nouvel employé</a>
        }
      </gs-en-tete-page>

      @if (aReprendre(); as n) {
        <div class="carte mb-4 flex flex-wrap items-center gap-3 p-4">
          <mat-icon aria-hidden="true" style="color: var(--gs-encre-2)">group_add</mat-icon>
          <span class="min-w-0 flex-1 basis-64">
            <span class="block font-medium">{{ n === 1 ? '1 membre de votre équipe n’a pas' : n + ' membres de votre équipe n’ont pas' }} encore de dossier d’employé</span>
            <span class="block text-sm" style="color: var(--gs-encre-2)">Leur nom et leur téléphone sont repris de leur compte. Il reste le contrat à remplir.</span>
          </span>
          <a mat-stroked-button routerLink="/personnel/equipe">Reprendre l’équipe</a>
        </div>
      }

      <div class="barre-outils">
        <mat-form-field appearance="outline" subscriptSizing="dynamic" class="recherche">
          <mat-icon matPrefix aria-hidden="true">search</mat-icon>
          <input matInput aria-label="Chercher un employé" placeholder="Nom, matricule ou poste"
                 [ngModel]="recherche()" (ngModelChange)="recherche.set($event)" />
        </mat-form-field>
        <gs-selecteur aria-label="Employés affichés" [options]="onglets" [valeur]="onglet()" (valeurChange)="changer($event)" />
      </div>

      @if (erreur(); as m) {
        <p class="message-erreur" role="alert"><mat-icon aria-hidden="true">error_outline</mat-icon><span>{{ m }}</span></p>
      } @else if (chargement()) {
        <div class="grid gap-2">@for (i of [1, 2, 3]; track i) { <div class="squelette h-20"></div> }</div>
      } @else if (visibles().length) {
        <ul class="m-0 grid list-none grid-cols-1 gap-2 p-0 md:grid-cols-2">
          @for (e of visibles(); track e.id) {
            <li>
              <a class="carte carte-cliquable flex flex-col items-start gap-2 p-4 sm:flex-row sm:gap-3 no-underline"
                 style="color: var(--mat-sys-on-surface)" [routerLink]="['/personnel', e.id]">
                <span class="w-full min-w-0 sm:flex-1">
                  <span class="block truncate font-medium">{{ e.nom }} {{ e.prenoms }}</span>
                  <span class="block truncate text-sm" style="color: var(--gs-encre-2)">
                    {{ e.contrat?.poste ?? 'Sans contrat' }}@if (e.contrat) { · {{ contrats[e.contrat.type] }} }@if (e.nomSite) { · {{ e.nomSite }} }
                  </span>
                  <span class="block text-xs" style="color: var(--gs-encre-3)">
                    {{ e.matricule }} ·
                    @if (e.sortie) { parti le {{ jour(e.sortie) }} — {{ sorties[e.motifSortie!] }} }
                    @else { depuis le {{ jour(e.embauche) }} · {{ e.conges.solde | number: '1.0-1' }} j de congé }
                  </span>
                </span>
                @if (e.alertes.length) {
                  <span class="grid gap-1 sm:justify-items-end">
                    @for (a of e.alertes; track a) { <gs-statut ton="alerte" icone="schedule">{{ a }}</gs-statut> }
                  </span>
                }
              </a>
            </li>
          }
        </ul>
      } @else if (recherche()) {
        <gs-etat-vide icone="search_off" [titre]="'Personne ne correspond à « ' + recherche() + ' »'" [filtre]="true" />
      } @else if (onglet() === 'partis') {
        <gs-etat-vide icone="badge" titre="Aucun départ" texte="Les employés partis gardent leur dossier et leurs bulletins ici." />
      } @else {
        <gs-etat-vide icone="badge" titre="Aucun employé pour l’instant"
                      texte="Créez un dossier par personne, y compris celles qui n’utilisent pas l’application : gardien, livreur, femme de ménage." />
      }
    </div>
  `,
})
export class Employes implements OnInit {
  private readonly service = inject(Personnel);
  private readonly session = inject(Session);

  protected readonly contrats = LIBELLE_CONTRAT;
  protected readonly sorties = LIBELLE_SORTIE;
  protected readonly jour = jourLisible;
  protected readonly onglets: OptionSelecteur<'presents' | 'partis'>[] = [
    { valeur: 'presents', libelle: 'Présents' },
    { valeur: 'partis', libelle: 'Partis' },
  ];
  protected readonly onglet = signal<'presents' | 'partis'>('presents');
  protected readonly recherche = signal('');
  protected readonly liste = signal<Employe[]>([]);
  protected readonly aReprendre = signal(0);
  protected readonly chargement = signal(true);
  protected readonly erreur = signal<string | null>(null);
  protected readonly peutEcrire = computed(() =>
    this.session.roles().some((r) => r === 'ROLE_ADMIN' || r === 'ROLE_MANAGER'),
  );
  protected readonly visibles = computed(() => {
    const mots = net(this.recherche());
    return this.liste().filter((e) =>
      net(`${e.nom} ${e.prenoms ?? ''} ${e.matricule} ${e.contrat?.poste ?? ''}`).includes(mots),
    );
  });

  ngOnInit(): void {
    this.charger();
    if (this.peutEcrire()) {
      this.service.equipeSansDossier().subscribe({
        next: (membres) => this.aReprendre.set(membres.filter((m) => !m.ecarte).length),
        // Une invitation de plus, pas l'objet de la page : sans reponse, elle ne s'affiche pas.
        error: () => undefined,
      });
    }
  }

  protected changer(onglet: 'presents' | 'partis'): void {
    this.onglet.set(onglet);
    this.charger();
  }

  private charger(): void {
    this.chargement.set(true);
    this.erreur.set(null);
    const onglet = this.onglet();
    this.service.employes(onglet === 'partis').subscribe({
      next: (liste) => {
        if (onglet === this.onglet()) {
          this.liste.set(liste);
          this.chargement.set(false);
        }
      },
      error: (echec: unknown) => {
        this.erreur.set(messageDErreur(echec, 'Les employés n’ont pas pu être chargés.'));
        this.chargement.set(false);
      },
    });
  }
}

function net(texte: string): string {
  return texte.trim().normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();
}
