import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { EnTetePage, EtatVide, Section } from '../design';
import { messageDErreur } from '../noyau/erreurs';
import { Session } from '../noyau/session';
import { CompteXen, MouvementXen, Xen } from './xen.service';

/** Les operations de Xen, dites comme le gerant les lirait. */
const LIBELLES: Record<string, string> = {
  MERCHANT_PAYMENT_CAPTURE: 'Paiement reçu',
  MERCHANT_PAYOUT: 'Remboursement',
  MERCHANT_TOPUP: 'Alimentation du compte',
};

/**
 * Le compte Xen du commerce : l'activer, voir son solde et ce qui l'a fait bouger.
 *
 * L'editeur y trouve le sien, celui qui recoit les abonnements : meme ecran, autre compte.
 */
@Component({
  selector: 'app-compte-xen',
  imports: [
    DatePipe,
    DecimalPipe,
    FormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    EnTetePage,
    EtatVide,
    Section,
  ],
  templateUrl: './compte-xen.html',
  styleUrl: './compte-xen.css',
})
export class CompteXenEcran implements OnInit {
  private readonly xen = inject(Xen);
  private readonly snack = inject(MatSnackBar);

  protected readonly editeur = inject(Session).roles().includes('ROLE_SUPER_ADMIN');
  protected readonly compte = signal<CompteXen | null>(null);
  protected readonly chargement = signal(true);
  protected readonly erreur = signal<string | null>(null);
  protected readonly numero = signal('');
  /** Le formulaire : ouvert d'office tant que le compte n'est pas active. */
  protected readonly modification = signal(false);
  protected readonly envoi = signal(false);
  /** Le mouvement dont on lit le detail. */
  protected readonly ouvert = signal<string | null>(null);

  protected readonly formulaire = computed(() => {
    const c = this.compte();
    return !!c?.disponible && (!c.numeroGerant || this.modification());
  });

  ngOnInit(): void {
    this.charger();
  }

  protected charger(): void {
    this.chargement.set(true);
    this.erreur.set(null);
    this.xen.compte(this.editeur).subscribe({
      next: (compte) => this.afficher(compte),
      error: (echec: unknown) => {
        this.chargement.set(false);
        this.erreur.set(messageDErreur(echec, 'Le compte Xen n’a pas pu être chargé.'));
      },
    });
  }

  protected modifier(): void {
    this.numero.set(this.compte()?.numeroGerant ?? '');
    this.modification.set(true);
  }

  protected enregistrer(): void {
    if (!this.numero().trim() || this.envoi()) {
      return;
    }
    this.envoi.set(true);
    this.erreur.set(null);
    this.xen.activer(this.editeur, this.numero()).subscribe({
      next: (compte) => {
        this.afficher(compte);
        this.modification.set(false);
        this.snack.open(
          this.editeur ? 'Les abonnements se paient avec Xen.' : 'La caisse propose maintenant Xen.',
          'Fermer',
          { duration: 4000 },
        );
      },
      error: (echec: unknown) => this.echouer(echec, 'Le numéro n’a pas pu être enregistré.'),
    });
  }

  protected desactiver(): void {
    if (this.envoi()) {
      return;
    }
    this.envoi.set(true);
    this.erreur.set(null);
    this.xen.desactiver().subscribe({
      next: (compte) => {
        this.afficher(compte);
        this.numero.set('');
        this.snack.open('La caisse ne propose plus Xen.', 'Fermer', { duration: 4000 });
      },
      error: (echec: unknown) => this.echouer(echec, 'Xen n’a pas pu être désactivé.'),
    });
  }

  protected basculer(cle: string): void {
    this.ouvert.update((o) => (o === cle ? null : cle));
  }

  protected libelle(m: MouvementXen): string {
    if (m.type in LIBELLES) {
      return LIBELLES[m.type];
    }
    return m.montant < 0 ? 'Sortie' : 'Entrée';
  }

  private afficher(compte: CompteXen): void {
    this.compte.set(compte);
    this.chargement.set(false);
    this.envoi.set(false);
  }

  private echouer(echec: unknown, defaut: string): void {
    this.envoi.set(false);
    this.erreur.set(messageDErreur(echec, defaut));
  }
}
