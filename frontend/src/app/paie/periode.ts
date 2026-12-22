import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Observable } from 'rxjs';
import { EnTetePage, EtatVide, Section, Statut, Tuile } from '../design';
import { messageDErreur } from '../noyau/erreurs';
import { Session } from '../noyau/session';
import { jourLisible, ouNul } from '../personnel/personnel.service';
import { iso } from '../rapports/periodes';
import { LIBELLE_VERSEMENT, MoyenVersement, Paie, PeriodeDetail, Versement, nomDuMois } from './paie.service';

/** La paie d'un mois : ses bulletins, sa validation, ses versements, et ce qu'il faut declarer. */
@Component({
  selector: 'app-periode-paie',
  imports: [
    DecimalPipe,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    EnTetePage,
    EtatVide,
    Section,
    Statut,
    Tuile,
  ],
  templateUrl: './periode.html',
})
export class PeriodePaie implements OnInit {
  private readonly service = inject(Paie);
  private readonly session = inject(Session);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);

  protected readonly moyens = LIBELLE_VERSEMENT;
  protected readonly moyensPossibles = Object.keys(LIBELLE_VERSEMENT) as MoyenVersement[];
  protected readonly jour = jourLisible;
  protected readonly mois = nomDuMois;

  protected readonly detail = signal<PeriodeDetail | null>(null);
  protected readonly erreur = signal<string | null>(null);
  protected readonly envoi = signal(false);
  /** Le geste qui attend une confirmation : valider fige, supprimer efface. */
  protected readonly aConfirmer = signal<'valider' | 'supprimer' | null>(null);
  /** A qui l'on note un versement : un bulletin, ou tous ceux qui restent. */
  protected readonly versementPour = signal<{ id: number | 'tous'; nom: string } | null>(null);
  protected v: Versement = { date: iso(new Date()), moyen: 'ESPECES', reference: null };

  protected readonly brouillon = computed(() => this.detail()?.periode.statut === 'BROUILLON');
  protected readonly estAdmin = computed(() => this.session.roles().includes('ROLE_ADMIN'));
  protected readonly resteAVerser = computed(() =>
    (this.detail()?.bulletins ?? []).filter((b) => !b.verseLe).reduce((s, b) => s + b.netAPayer, 0),
  );
  protected readonly aDeclarer = computed(() =>
    (this.detail()?.cotisations ?? []).reduce((s, c) => s + c.total, 0),
  );

  ngOnInit(): void {
    this.service.periode(this.id).subscribe({
      next: (d) => this.detail.set(d),
      error: (echec: unknown) => this.erreur.set(messageDErreur(echec, 'Cette paie n’a pas pu être ouverte.')),
    });
  }

  private get id(): number {
    return Number(this.route.snapshot.paramMap.get('id'));
  }

  protected recalculer(): void {
    this.envoyer(this.service.recalculer(this.id), 'Paie recalculée.');
  }

  protected valider(): void {
    this.aConfirmer.set(null);
    this.envoyer(this.service.valider(this.id), 'Paie validée. Les bulletins sont prêts à imprimer.');
  }

  protected rouvrir(): void {
    this.envoyer(this.service.rouvrir(this.id), 'Paie rouverte.');
  }

  protected supprimer(): void {
    this.envoi.set(true);
    this.erreur.set(null);
    this.service.supprimer(this.id).subscribe({
      next: () => void this.router.navigate(['/paie']),
      error: (echec: unknown) => {
        this.envoi.set(false);
        this.erreur.set(messageDErreur(echec, 'Le brouillon n’a pas pu être supprimé.'));
      },
    });
  }

  protected verser(): void {
    const cible = this.versementPour();
    if (!cible) {
      return;
    }
    const v = { ...this.v, reference: ouNul(this.v.reference) };
    this.versementPour.set(null);
    this.envoyer(
      cible.id === 'tous' ? this.service.verserTout(this.id, v) : this.service.verser(cible.id, v),
      'Versement noté.',
    );
  }

  protected retirerVersement(idBulletin: number): void {
    this.envoyer(this.service.retirerVersement(idBulletin), 'Versement retiré.');
  }

  protected telecharger(): void {
    this.envoi.set(true);
    this.service.classeur(this.id).subscribe({
      next: (contenu) => {
        this.envoi.set(false);
        const url = URL.createObjectURL(contenu);
        const lien = document.createElement('a');
        lien.href = url;
        lien.download = `Paie_${this.detail()!.periode.mois.slice(0, 7)}.xlsx`;
        lien.click();
        URL.revokeObjectURL(url);
      },
      error: (echec: unknown) => {
        this.envoi.set(false);
        this.erreur.set(messageDErreur(echec, 'Le classeur n’a pas pu être préparé.'));
      },
    });
  }

  private envoyer(appel: Observable<PeriodeDetail>, message: string): void {
    if (this.envoi()) {
      return;
    }
    this.envoi.set(true);
    this.erreur.set(null);
    appel.subscribe({
      next: (d) => {
        this.envoi.set(false);
        this.detail.set(d);
        this.snack.open(message, 'Fermer', { duration: 3000 });
      },
      error: (echec: unknown) => {
        this.envoi.set(false);
        this.erreur.set(messageDErreur(echec, 'L’opération a échoué.'));
      },
    });
  }
}
