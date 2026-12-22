import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { EnTetePage, Section, Statut, TonStatut } from '../design';
import { messageDErreur } from '../noyau/erreurs';
import { PaiementQr } from '../xen/paiement-qr';
import { PaiementXen, Xen } from '../xen/xen.service';
import {
  Abonnements,
  FormuleAbonnement,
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
 * Avec Xen, il paie ici et l'echeance se reporte aussitot. Par Mobile Money, virement ou especes,
 * c'est l'editeur qui enregistre le paiement a reception : la page dit alors comment payer.
 */
@Component({
  selector: 'app-mon-abonnement',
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
    Section,
    Statut,
    PaiementQr,
  ],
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

  private readonly xen = inject(Xen);
  private readonly snack = inject(MatSnackBar);

  /** L'editeur accepte-t-il Xen ? Sinon la page ne montre que ses instructions. */
  protected readonly payable = signal(false);
  protected readonly formule = signal<FormuleAbonnement | null>(null);
  protected readonly numero = signal('');
  protected readonly envoi = signal(false);
  protected readonly erreurPaiement = signal<string | null>(null);
  protected readonly enCours = signal<PaiementXen | null>(null);
  /** Le numero a qui la demande est partie ; nul quand c'est un QR. */
  protected readonly destinataire = signal<string | null>(null);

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

  protected choisir(formule: FormuleAbonnement): void {
    this.formule.set(formule);
    this.erreurPaiement.set(null);
  }

  /** Un QR a scanner, ou une demande a un numero : le gerant lit souvent cette page sur le telephone qui paie. */
  protected payer(parNumero: boolean): void {
    const formule = this.formule();
    const numero = parNumero ? this.numero().trim() : null;
    if (!formule || this.envoi() || numero === '') {
      return;
    }
    this.envoi.set(true);
    this.erreurPaiement.set(null);
    this.xen.payerLAbonnement(formule, numero).subscribe({
      next: (paiement) => {
        this.envoi.set(false);
        if (paiement.statut !== 'EN_ATTENTE') {
          this.finir(paiement);
          return;
        }
        this.destinataire.set(numero);
        this.enCours.set(paiement);
      },
      error: (echec: unknown) => {
        this.envoi.set(false);
        this.erreurPaiement.set(messageDErreur(echec, 'La demande n’a pas pu être envoyée.'));
      },
    });
  }

  protected finir(paiement: PaiementXen): void {
    this.enCours.set(null);
    if (paiement.statut !== 'PAYE') {
      this.erreurPaiement.set('Rien n’a été payé.');
      return;
    }
    this.formule.set(null);
    this.snack.open('Abonnement payé, merci. Votre échéance est reportée.', 'Fermer', { duration: 6000 });
    this.abonnements.charger().subscribe({ error: () => undefined });
  }

  ngOnInit(): void {
    this.xen.abonnementPayable().subscribe({
      next: (r) => this.payable.set(r.payable),
      error: () => undefined,
    });
    this.abonnements.charger().subscribe({
      next: () => this.chargement.set(false),
      error: (echec: unknown) => {
        this.chargement.set(false);
        this.erreur.set(messageDErreur(echec, 'L’abonnement n’a pas pu être chargé.'));
      },
    });
  }
}
