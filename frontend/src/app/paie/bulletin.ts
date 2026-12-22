import { Component, ElementRef, OnInit, computed, inject, signal, viewChild } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Section } from '../design';
import { Entreprise } from '../noyau/entreprise';
import { messageDErreur } from '../noyau/erreurs';
import { imprimerEnA4 } from '../noyau/impression';
import { jourLisible } from '../personnel/personnel.service';
import { ChampsPrimes } from './champs-primes';
import { Bulletin, HeuresSup, LIBELLE_VERSEMENT, Paie, Prime, nomDuMois } from './paie.service';

/** Un bulletin de paie : la feuille a remettre, et, tant que le mois est en brouillon, ses variables. */
@Component({
  selector: 'app-bulletin',
  imports: [
    DecimalPipe,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    Section,
    ChampsPrimes,
  ],
  templateUrl: './bulletin.html',
  styleUrl: './bulletin.css',
})
export class BulletinEcran implements OnInit {
  private readonly service = inject(Paie);
  private readonly entreprise = inject(Entreprise);
  private readonly route = inject(ActivatedRoute);
  private readonly snack = inject(MatSnackBar);
  private readonly feuille = viewChild<ElementRef<HTMLElement>>('feuille');

  protected readonly commerce = this.entreprise.mienne;
  protected readonly moyens = LIBELLE_VERSEMENT;
  protected readonly mois = nomDuMois;
  protected readonly jour = jourLisible;
  /** Sans les majorations : elles suivent le bareme, et se lisent sur le bulletin calcule. */
  protected readonly heures: { cle: keyof HeuresSup; libelle: string }[] = [
    { cle: 'jour1', libelle: '8 premières heures' },
    { cle: 'jour2', libelle: '8 suivantes' },
    { cle: 'jour3', libelle: 'Au-delà' },
    { cle: 'dimanche', libelle: 'Dimanche' },
    { cle: 'nuit', libelle: 'Nuit' },
  ];

  protected readonly bulletin = signal<Bulletin | null>(null);
  protected readonly erreur = signal<string | null>(null);
  protected readonly envoi = signal(false);
  protected h: HeuresSup = { jour1: 0, jour2: 0, jour3: 0, dimanche: 0, nuit: 0 };
  protected primes: Prime[] = [];

  protected readonly brouillon = computed(() => this.bulletin()?.resume.statut === 'BROUILLON');
  /** Les avances se lisent sous le net, pas parmi les cotisations. */
  protected readonly lignes = computed(() => (this.bulletin()?.lignes ?? []).filter((l) => !estAvance(l.code)));
  protected readonly reprises = computed(() => (this.bulletin()?.lignes ?? []).filter((l) => estAvance(l.code)));

  ngOnInit(): void {
    this.entreprise.charger().subscribe({ error: () => undefined });
    this.service.bulletin(Number(this.route.snapshot.paramMap.get('id'))).subscribe({
      next: (b) => this.poser(b),
      error: (echec: unknown) => this.erreur.set(messageDErreur(echec, 'Ce bulletin n’a pas pu être ouvert.')),
    });
  }

  private poser(b: Bulletin): void {
    this.bulletin.set(b);
    this.h = { ...b.heuresSup };
    this.primes = b.primes.map((p) => ({ ...p }));
  }

  protected saisir(): void {
    const b = this.bulletin();
    if (!b || this.envoi()) {
      return;
    }
    this.envoi.set(true);
    this.erreur.set(null);
    this.service.saisir(b.resume.id, this.h, this.primes).subscribe({
      next: (rendu) => {
        this.envoi.set(false);
        this.poser(rendu);
        this.snack.open('Bulletin recalculé.', 'Fermer', { duration: 3000 });
      },
      error: (echec: unknown) => {
        this.envoi.set(false);
        this.erreur.set(messageDErreur(echec, 'La saisie n’a pas pu être enregistrée.'));
      },
    });
  }

  protected imprimer(): void {
    const feuille = this.feuille()?.nativeElement;
    const b = this.bulletin();
    if (feuille && b) {
      const nom = b.resume.nom.normalize('NFD').replace(/\p{M}/gu, '').replace(/[^A-Za-z0-9]+/g, '-');
      imprimerEnA4(feuille, `Bulletin_${nom}_${b.resume.mois.slice(0, 7)}`);
    }
  }
}

function estAvance(code: string): boolean {
  return code === 'ACOMPTE' || code === 'AVANCE';
}
