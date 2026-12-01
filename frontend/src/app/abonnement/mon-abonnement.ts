import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { EnTetePage, Section, Statut, TonStatut } from '../design';
import { messageDErreur } from '../noyau/erreurs';
import {
  Abonnements,
  LIBELLE_FORMULE,
  LIBELLE_MOYEN,
  LIBELLE_STATUT,
  StatutAbonnement,
} from './abonnement.service';

/** Le ton de chaque statut : vert quand tout va, orange quand il faut agir, rouge quand c'est ferme. */
export const TON_STATUT: Record<StatutAbonnement, TonStatut> = {
  EN_ATTENTE: 'alerte',
  ESSAI: 'promo',
  ACTIF: 'ok',
  EN_RETARD: 'alerte',
  ECHU: 'danger',
  SUSPENDU: 'danger',
};

/**
 * L'abonnement du commerce, vu par son gerant : ou il en est, jusqu'a quand, combien et comment
 * payer, et ce qui a deja ete paye.
 *
 * Il n'y a pas de bouton « Payer » : le paiement se fait par Mobile Money, virement ou especes, et
 * c'est l'editeur qui l'enregistre a reception. La page dit donc comment payer, et montre l'echeance
 * se reporter des que c'est fait.
 */
@Component({
  selector: 'app-mon-abonnement',
  imports: [DatePipe, DecimalPipe, MatIconModule, MatProgressBarModule, EnTetePage, Section, Statut],
  templateUrl: './mon-abonnement.html',
  styleUrl: './mon-abonnement.css',
})
export class MonAbonnement implements OnInit {
  private readonly abonnements = inject(Abonnements);

  protected readonly abonnement = this.abonnements.courant;
  protected readonly chargement = signal(true);
  protected readonly erreur = signal<string | null>(null);
  protected readonly libelleStatut = LIBELLE_STATUT;
  protected readonly libelleFormule = LIBELLE_FORMULE;
  protected readonly libelleMoyen = LIBELLE_MOYEN;
  protected readonly tonStatut = TON_STATUT;

  /** La phrase qui dit ou l'on en est, en clair. */
  protected readonly situation = computed(() => {
    const a = this.abonnement();
    if (!a) {
      return '';
    }
    const jours = a.joursRestants;
    switch (a.statut) {
      case 'EN_ATTENTE':
        return 'Votre commerce attend son activation. Configurez-le dès maintenant : catalogue, clients, équipe, tickets. La vente s’ouvrira dès l’activation.';
      case 'ESSAI':
        return jours != null ? `Votre année offerte court encore ${jours} jour${jours > 1 ? 's' : ''}.` : 'Votre année offerte court.';
      case 'ACTIF':
        return jours != null ? `Votre abonnement court encore ${jours} jour${jours > 1 ? 's' : ''}.` : 'Votre commerce n’est soumis à aucune échéance.';
      case 'EN_RETARD':
        return 'L’échéance est passée. Vous pouvez encore travailler quelques jours : réglez votre abonnement pour éviter la fermeture.';
      case 'ECHU':
        return 'L’abonnement a expiré : l’accès est fermé.';
      case 'SUSPENDU':
        return 'L’accès à votre commerce est suspendu. Contactez l’éditeur.';
    }
  });

  ngOnInit(): void {
    this.abonnements.charger().subscribe({
      next: () => this.chargement.set(false),
      error: (echec: unknown) => {
        this.chargement.set(false);
        this.erreur.set(messageDErreur(echec, 'L’abonnement n’a pas pu être chargé.'));
      },
    });
  }
}
