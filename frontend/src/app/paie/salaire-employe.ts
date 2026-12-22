import { Component, OnInit, inject, input, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Observable } from 'rxjs';
import { Section, Statut } from '../design';
import { messageDErreur } from '../noyau/erreurs';
import { jourLisible, ouNul } from '../personnel/personnel.service';
import { iso } from '../rapports/periodes';
import { ChampsPrimes } from './champs-primes';
import {
  Avance,
  LIBELLE_VERSEMENT,
  MoyenVersement,
  NouvelleAvance,
  Paie,
  Remuneration,
  SalaireDEmploye,
  nomDuMois,
} from './paie.service';

function avanceVierge(): NouvelleAvance {
  return { type: 'AVANCE', verseeLe: iso(new Date()), montant: 0, mensualite: null, moyen: 'ESPECES', motif: null };
}

/** Ce que gagne un employe, ce qu'on lui a avance, et ses bulletins. */
@Component({
  selector: 'app-salaire-employe',
  imports: [
    DecimalPipe,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    Section,
    Statut,
    ChampsPrimes,
  ],
  templateUrl: './salaire-employe.html',
})
export class SalaireEmploye implements OnInit {
  private readonly service = inject(Paie);
  private readonly snack = inject(MatSnackBar);

  readonly idEmploye = input.required<number>();

  protected readonly moyens = LIBELLE_VERSEMENT;
  protected readonly moyensPossibles = Object.keys(LIBELLE_VERSEMENT) as MoyenVersement[];
  protected readonly jour = jourLisible;
  protected readonly mois = nomDuMois;

  protected readonly salaire = signal<SalaireDEmploye | null>(null);
  protected readonly erreur = signal<string | null>(null);
  protected readonly erreurAvance = signal<string | null>(null);
  protected readonly envoi = signal(false);

  /** La remuneration en cours de saisie ; `moisEffet` est celui du champ « mois ». */
  protected r: Remuneration | null = null;
  protected moisEffet = '';
  protected a: NouvelleAvance | null = null;

  ngOnInit(): void {
    this.service.salaire(this.idEmploye()).subscribe({
      next: (s) => {
        this.salaire.set(s);
        if (!s.remunerations.length) {
          this.ouvrirSalaire();
        }
      },
      error: (echec: unknown) => this.erreur.set(messageDErreur(echec, 'Le salaire n’a pas pu être lu.')),
    });
  }

  /** Repart de la remuneration en cours : on change le plus souvent un seul chiffre. */
  protected ouvrirSalaire(): void {
    const actuel = this.salaire()?.remunerations[0];
    this.r = actuel
      ? { ...actuel, id: null, primes: actuel.primes.map((p) => ({ ...p })) }
      : {
          id: null, effetLe: '', salaireBase: null, transport: null, logement: false, electricite: false, eau: false,
          nourriture: false, domestiques: 0, vehicules: 0, telephone: false, carburant: false, gardiennage: false,
          internet: false, primes: [],
        };
    this.moisEffet = iso(new Date()).slice(0, 7);
    this.erreur.set(null);
  }

  protected enregistrerSalaire(): void {
    if (!this.r) {
      return;
    }
    const corps: Remuneration = {
      ...this.r,
      effetLe: `${this.moisEffet}-01`,
      transport: this.r.transport ?? 0,
      domestiques: this.r.domestiques ?? 0,
      vehicules: this.r.vehicules ?? 0,
    };
    this.envoyer(this.service.remunerer(this.idEmploye(), corps), 'Salaire enregistré.', this.erreur, () => (this.r = null));
  }

  protected retirer(r: Remuneration): void {
    this.envoyer(this.service.retirerRemuneration(this.idEmploye(), r.id!), 'Salaire retiré.', this.erreur);
  }

  protected ouvrirAvance(): void {
    this.a = avanceVierge();
    this.erreurAvance.set(null);
  }

  protected enregistrerAvance(): void {
    if (!this.a) {
      return;
    }
    const corps = { ...this.a, motif: ouNul(this.a.motif) };
    this.envoyer(this.service.avancer(this.idEmploye(), corps), 'Avance notée.', this.erreurAvance, () => (this.a = null));
  }

  protected annulerAvance(a: Avance): void {
    this.envoyer(this.service.annulerAvance(a.id), 'Avance annulée.', this.erreurAvance);
  }

  private envoyer(
    appel: Observable<SalaireDEmploye>,
    message: string,
    erreur: typeof this.erreur,
    ensuite?: () => void,
  ): void {
    if (this.envoi()) {
      return;
    }
    this.envoi.set(true);
    erreur.set(null);
    appel.subscribe({
      next: (s) => {
        this.envoi.set(false);
        this.salaire.set(s);
        ensuite?.();
        this.snack.open(message, 'Fermer', { duration: 3000 });
      },
      error: (echec: unknown) => {
        this.envoi.set(false);
        erreur.set(messageDErreur(echec, 'L’enregistrement a échoué.'));
      },
    });
  }
}
