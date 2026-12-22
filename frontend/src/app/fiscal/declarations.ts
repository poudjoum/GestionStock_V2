import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { DecimalPipe, NgTemplateOutlet } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { EnTetePage, EtatVide, Section, Statut, Tuile } from '../design';
import { messageDErreur } from '../noyau/erreurs';
import { Session } from '../noyau/session';
import { jourLisible, ouNul } from '../personnel/personnel.service';
import { iso } from '../rapports/periodes';
import { Alertes } from './alertes';
import { Declaration, Echeancier, Fiscal } from './fiscal.service';

/** Ce qu'il faut declarer, pour quand, et combien. Rien ne part d'ici : on note ce qu'on a fait. */
@Component({
  selector: 'app-declarations',
  imports: [
    Alertes,
    DecimalPipe,
    NgTemplateOutlet,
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
    Tuile,
  ],
  templateUrl: './declarations.html',
})
export class DeclarationsEcran implements OnInit {
  private readonly service = inject(Fiscal);
  private readonly session = inject(Session);
  private readonly snack = inject(MatSnackBar);

  protected readonly jour = jourLisible;
  protected readonly echeancier = signal<Echeancier | null>(null);
  protected readonly erreur = signal<string | null>(null);
  protected readonly envoi = signal(false);
  /** La declaration qu'on est en train de noter faite, par sa cle. */
  protected readonly enSaisie = signal<string | null>(null);
  protected readonly toutes = signal(false);
  protected faiteLe = iso(new Date());
  protected reference = '';

  protected readonly estAdmin = computed(() => this.session.roles().includes('ROLE_ADMIN'));
  protected readonly aFaire = computed(() => this.selon('EN_RETARD', 'A_FAIRE'));
  protected readonly enCours = computed(() => this.selon('EN_COURS'));
  protected readonly faites = computed(() => this.selon('FAITE').reverse());
  protected readonly aPayer = computed(() => this.aFaire().reduce((s, d) => s + (d.montant ?? 0), 0));
  protected readonly retards = computed(() => this.selon('EN_RETARD').length);
  protected readonly partDuPlafond = computed(() => {
    const e = this.echeancier();
    return e?.plafond ? Math.round(((e.ventesAnnee ?? 0) / e.plafond) * 100) : 0;
  });

  ngOnInit(): void {
    this.service.echeancier().subscribe({
      next: (e) => this.echeancier.set(e),
      error: (echec: unknown) => this.erreur.set(messageDErreur(echec, 'Les déclarations n’ont pas pu être chargées.')),
    });
  }

  protected cle(d: Declaration): string {
    return `${d.type}|${d.debut}`;
  }

  protected saisir(d: Declaration): void {
    this.reference = '';
    this.faiteLe = iso(new Date());
    this.enSaisie.set(this.cle(d));
  }

  protected noter(d: Declaration): void {
    this.envoyer(this.service.noterFaite(d, this.faiteLe, ouNul(this.reference)), 'C’est noté : cette déclaration est faite.');
  }

  protected retirer(d: Declaration): void {
    this.envoyer(this.service.retirer(d.id!), 'La déclaration est de nouveau à faire.');
  }

  private selon(...etats: Declaration['etat'][]): Declaration[] {
    return (this.echeancier()?.declarations ?? []).filter((d) => etats.includes(d.etat));
  }

  private envoyer(appel: Observable<Echeancier>, message: string): void {
    if (this.envoi()) {
      return;
    }
    this.envoi.set(true);
    this.erreur.set(null);
    appel.subscribe({
      next: (e) => {
        this.echeancier.set(e);
        this.enSaisie.set(null);
        this.envoi.set(false);
        this.snack.open(message, 'Fermer', { duration: 4000 });
      },
      error: (echec: unknown) => {
        this.envoi.set(false);
        this.erreur.set(messageDErreur(echec, 'Cela n’a pas pu être noté.'));
      },
    });
  }
}
