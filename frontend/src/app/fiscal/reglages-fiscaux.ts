import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatRadioModule } from '@angular/material/radio';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { EnTetePage, Section } from '../design';
import { messageDErreur } from '../noyau/erreurs';
import { iso } from '../rapports/periodes';
import { Fiscal, ReglagesFiscaux, nomDePeriode } from './fiscal.service';

/** Le regime du commerce, et le mois ou l'outil prend la suite. */
@Component({
  selector: 'app-reglages-fiscaux',
  imports: [
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatRadioModule,
    MatSelectModule,
    EnTetePage,
    Section,
  ],
  templateUrl: './reglages-fiscaux.html',
})
export class ReglagesFiscauxEcran implements OnInit {
  private readonly service = inject(Fiscal);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);

  protected readonly moisCourant = iso(new Date()).slice(0, 7);
  protected readonly reglages = signal<ReglagesFiscaux | null>(null);
  protected readonly erreur = signal<string | null>(null);
  protected readonly envoi = signal(false);

  ngOnInit(): void {
    this.service.reglages().subscribe({
      next: (r) => this.reglages.set(r),
      error: (echec: unknown) => this.erreur.set(messageDErreur(echec, 'Les réglages n’ont pas pu être lus.')),
    });
  }

  /** Changer de premier mois change ce qui precede : on reprend ce que l'outil connait deja. */
  protected changerDepuis(r: ReglagesFiscaux, mois: string): void {
    if (!mois) {
      return;
    }
    r.depuis = `${mois}-01`;
    this.service.ventesConnues(r.depuis).subscribe({
      next: (v) => this.reglages.set({ ...r, ventesAvant: v.avant, ventesAnneePrecedente: v.anneePrecedente }),
      error: () => undefined,
    });
  }

  protected annee(r: ReglagesFiscaux): number {
    return Number(r.depuis.slice(0, 4));
  }

  protected nomDuMois(r: ReglagesFiscaux): string {
    return nomDePeriode('MOIS', r.depuis);
  }

  protected enregistrer(r: ReglagesFiscaux): void {
    this.envoi.set(true);
    this.erreur.set(null);
    this.service.regler(r).subscribe({
      next: () => {
        this.snack.open('Réglages enregistrés.', 'Fermer', { duration: 3000 });
        void this.router.navigate(['/declarations']);
      },
      error: (echec: unknown) => {
        this.envoi.set(false);
        this.erreur.set(messageDErreur(echec, 'Les réglages n’ont pas pu être enregistrés.'));
      },
    });
  }
}
