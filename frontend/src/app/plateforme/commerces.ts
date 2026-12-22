import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { messageDErreur } from '../noyau/erreurs';
import {
  Abonnements,
  FormuleAbonnement,
  LIBELLE_FORMULE,
  LIBELLE_MOYEN,
  MoyenPaiement,
  Paiement,
  Reglages,
} from '../abonnement/abonnement.service';
import { Statut, Tendance } from '../design';
import type { StatutAffiche } from '../noyau/statuts';
import {
  CommerceDto,
  InscriptionDto,
  Plateforme,
  ResumePlateformeDto,
  StatutAbonnement,
} from './plateforme.service';

/**
 * Ce que l'activite d'un commerce appelle. Le danger pour celui qui decroche : c'est un client a
 * rappeler aujourd'hui ; l'alerte pour celui qui ralentit ; le neutre pour celui qui n'a pas demarre.
 */
const SANTES: Record<string, StatutAffiche> = {
  DECROCHE: { libelle: 'Décroche', ton: 'danger', icone: 'trending_down' },
  RALENTIT: { libelle: 'Ralentit', ton: 'alerte', icone: 'trending_flat' },
  PAS_DEMARRE: { libelle: 'Pas démarré', ton: 'neutre', icone: 'hourglass_empty' },
  ACTIF: { libelle: 'Actif', ton: 'ok', icone: 'trending_up' },
};

/** Ce que chaque statut dit, et de quelle couleur. Une seule table, lue par tout l'écran. */
const STATUTS: Record<StatutAbonnement, { libelle: string; fond: string; texte: string }> = {
  EN_ATTENTE: { libelle: 'À activer', fond: 'var(--gs-alerte-fond)', texte: 'var(--gs-alerte)' },
  ESSAI: { libelle: 'Année offerte', fond: 'var(--gs-accent-doux)', texte: 'var(--gs-accent)' },
  EN_RETARD: { libelle: 'En retard', fond: 'var(--gs-alerte-fond)', texte: 'var(--gs-alerte)' },
  ACTIF: {
    libelle: 'Actif',
    fond: 'var(--mat-sys-primary-container)',
    texte: 'var(--mat-sys-on-primary-container)',
  },
  ECHU: {
    libelle: 'Échu',
    fond: 'var(--mat-sys-error-container)',
    texte: 'var(--mat-sys-on-error-container)',
  },
  SUSPENDU: {
    libelle: 'Suspendu',
    fond: 'var(--mat-sys-surface-container-highest)',
    texte: 'var(--mat-sys-on-surface-variant)',
  },
};

/** Un commerce vide, prêt à être rempli par le formulaire d'inscription. */
function brouillonVierge(): InscriptionDto {
  return {
    // La TVA est celle du Cameroun par défaut ; le gérant la corrigera dans « Le magasin » s'il
    // n'y est pas assujetti.
    entreprise: { assujettieTva: true, tauxTva: 19.25, adresse: { pays: 'Cameroun' } },
    administrateur: {},
  };
}

/**
 * La plateforme : les commerces hébergés, leur abonnement, leur activité.
 *
 * <b>Qui, et où.</b> L'éditeur, assis à son bureau, devant un grand écran. C'est ce qui décide de
 * la mise en page : un tableau dense plutôt que des cartes, parce qu'on vient comparer des lignes
 * entre elles — quel abonnement arrive à terme, quel client ne se sert plus de l'outil.
 *
 * <b>Ce qu'on vient voir en trois secondes.</b> Combien de commerces, et combien demandent une
 * action. Les échus et ceux qui arrivent à échéance sont donc les deux nombres qui portent une
 * couleur ; les autres restent gris.
 *
 * <b>Le geste.</b> Inscrire un commerce. Il a son bouton, en haut à droite, et il est le seul de
 * cet écran à être plein — tout le reste se consulte.
 */
@Component({
  selector: 'app-commerces',
  imports: [
    DecimalPipe,
    FormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    MatTooltipModule,
    Statut,
    Tendance,
  ],
  templateUrl: './commerces.html',
})
export class Commerces implements OnInit {
  private readonly service = inject(Plateforme);

  protected sante(c: CommerceDto): StatutAffiche {
    return SANTES[c.sante ?? 'PAS_DEMARRE'];
  }

  /** « il y a 3 j », « aujourd'hui » : depuis quand le commerce n'a pas vendu. */
  protected depuis(instant: string | undefined): string {
    if (!instant) return 'jamais';
    const jours = Math.floor((Date.now() - new Date(instant).getTime()) / 86_400_000);
    return jours <= 0 ? 'aujourd’hui' : jours === 1 ? 'hier' : `il y a ${jours} j`;
  }
  private readonly snack = inject(MatSnackBar);
  private readonly abonnements = inject(Abonnements);

  // Le paiement recu d'un commerce
  protected readonly libelleFormule = LIBELLE_FORMULE;
  protected readonly libelleMoyen = LIBELLE_MOYEN;
  protected readonly formules: FormuleAbonnement[] = ['MENSUELLE', 'ANNUELLE'];
  protected readonly moyens: MoyenPaiement[] = ['MOBILE_MONEY', 'VIREMENT', 'ESPECES', 'CARTE', 'AUTRE'];
  protected readonly paiementPour = signal<CommerceDto | null>(null);
  protected readonly historique = signal<Paiement[]>([]);
  protected readonly paiement = signal<{
    formule: FormuleAbonnement;
    montant: number | null;
    moyen: MoyenPaiement;
    reference: string;
    payeLe: string;
  }>({ formule: 'MENSUELLE', montant: null, moyen: 'MOBILE_MONEY', reference: '', payeLe: '' });
  protected readonly paiementEnCours = signal(false);
  protected readonly erreurPaiement = signal<string | null>(null);

  // Les reglages de la plateforme : tarifs et facon de payer
  protected readonly reglagesOuverts = signal(false);
  protected readonly reglages = signal<Reglages>({ prixMensuel: null, prixAnnuel: null, instructionsPaiement: null });
  protected readonly reglagesEnCours = signal(false);
  protected readonly erreurReglages = signal<string | null>(null);

  protected readonly chargement = signal(true);
  protected readonly erreur = signal<string | null>(null);
  protected readonly commerces = signal<CommerceDto[]>([]);
  protected readonly resume = signal<ResumePlateformeDto | null>(null);
  protected readonly enCours = signal<number | null>(null);

  // L'inscription
  protected readonly formulaireOuvert = signal(false);
  protected readonly brouillon = signal<InscriptionDto>(brouillonVierge());
  protected readonly inscriptionEnCours = signal(false);
  protected readonly erreurInscription = signal<string | null>(null);

  protected readonly statuts = STATUTS;

  /** Ceux qui demandent quelque chose, en tête : un écran de suivi montre d'abord ce qui cloche. */
  protected readonly aTraiter = computed(() =>
    this.commerces().filter(
      (c) => (c.statut !== 'ACTIF' && c.statut !== 'ESSAI') || (c.joursRestants ?? 999) <= 30,
    ),
  );

  ngOnInit(): void {
    this.charger();
    this.abonnements.reglages().subscribe({ next: (r) => this.reglages.set(r), error: () => undefined });
  }

  private charger(): void {
    this.chargement.set(true);
    this.service.commerces().subscribe({
      next: (commerces) => {
        this.commerces.set(commerces);
        this.chargement.set(false);
      },
      error: (echec: unknown) => {
        this.erreur.set(messageDErreur(echec, 'La plateforme n’a pas pu être lue.'));
        this.chargement.set(false);
      },
    });
    this.service.resume().subscribe({
      next: (resume) => this.resume.set(resume),
      error: () => this.resume.set(null),
    });
  }

  protected libelleDuStatut(statut: StatutAbonnement | undefined): string {
    return statut ? STATUTS[statut].libelle : '—';
  }

  /**
   * Ce que dit l'échéance, en clair.
   *
   * « Dans 12 jours » plutôt qu'une date seule : c'est le délai qui décide d'une relance, et
   * compter les jours de tête à chaque ligne est exactement ce qu'un écran doit épargner.
   */
  protected echeanceLisible(commerce: CommerceDto): string {
    const jours = commerce.joursRestants;
    if (jours === null || jours === undefined) {
      return 'Sans abonnement';
    }
    if (jours < 0) {
      return `Échu depuis ${-jours} jour${-jours > 1 ? 's' : ''}`;
    }
    if (jours === 0) {
      return 'Échoit aujourd’hui';
    }
    return `Dans ${jours} jour${jours > 1 ? 's' : ''}`;
  }

  protected renouveler(commerce: CommerceDto): void {
    this.agir(commerce, this.service.renouveler(commerce.id!), (rendu) =>
      `${rendu.nom} est renouvelé jusqu’au ${rendu.abonnementEcheance}.`,
    );
  }

  /** Ouvre a la vente un commerce inscrit par lui-meme. */
  protected activer(commerce: CommerceDto): void {
    this.agir(commerce, this.service.activer(commerce.id!), (rendu) =>
      `${rendu.nom} est activé : il peut vendre. Son gérant est prévenu.`,
    );
  }

  protected suspendre(commerce: CommerceDto): void {
    this.agir(commerce, this.service.suspendre(commerce.id!), (rendu) =>
      `${rendu.nom} est suspendu : ses comptes n’entrent plus.`,
    );
  }

  protected reprendre(commerce: CommerceDto): void {
    this.agir(commerce, this.service.reprendre(commerce.id!), (rendu) =>
      `${rendu.nom} est rouvert.`,
    );
  }

  /** L'option RH et paie, commerce par commerce. */
  protected basculerRhPaie(commerce: CommerceDto): void {
    const active = !commerce.rhPaieActive;
    this.agir(commerce, this.service.ouvrirRhPaie(commerce.id!, active), (rendu) =>
      active
        ? `RH et paie ouverte pour ${rendu.nom}.`
        : `RH et paie fermée pour ${rendu.nom}. Ses dossiers et ses bulletins sont gardés.`,
    );
  }

  /** L'option Impots et bilans, independante de la precedente. */
  protected basculerFiscalite(commerce: CommerceDto): void {
    const active = !commerce.fiscaliteActive;
    this.agir(commerce, this.service.ouvrirFiscalite(commerce.id!, active), (rendu) =>
      active
        ? `Impôts et bilans ouverts pour ${rendu.nom}.`
        : `Impôts et bilans fermés pour ${rendu.nom}. Ses dépenses et ses déclarations sont gardées.`,
    );
  }

  /**
   * Le tronc commun de ces actions : marquer la ligne, remplacer ce que le serveur rend, dire
   * ce qui vient de se passer.
   *
   * Le serveur rend la ligne entière plutôt qu'un accusé de réception : les compteurs et le statut
   * se recalculent chez lui, et l'écran n'a pas à deviner ce qu'ils sont devenus.
   */
  private agir(
    commerce: CommerceDto,
    appel: ReturnType<Plateforme['suspendre']>,
    message: (rendu: CommerceDto) => string,
  ): void {
    if (this.enCours() !== null || !commerce.id) {
      return;
    }
    this.enCours.set(commerce.id);
    this.erreur.set(null);
    appel.subscribe({
      next: (rendu) => {
        this.enCours.set(null);
        this.commerces.update((liste) => liste.map((c) => (c.id === rendu.id ? rendu : c)));
        this.service.resume().subscribe({ next: (r) => this.resume.set(r) });
        this.snack.open(message(rendu), 'Fermer', { duration: 5000 });
      },
      error: (echec: unknown) => {
        this.enCours.set(null);
        this.erreur.set(messageDErreur(echec, 'L’opération n’a pas pu être enregistrée.'));
      },
    });
  }

  /** Le prix de la formule, pose d'office : l'editeur n'a qu'a confirmer ce qu'il a recu. */
  private prixDe(formule: FormuleAbonnement): number | null {
    const r = this.reglages();
    return formule === 'MENSUELLE' ? r.prixMensuel : r.prixAnnuel;
  }

  protected ouvrirLePaiement(commerce: CommerceDto): void {
    if (!commerce.id) {
      return;
    }
    this.erreurPaiement.set(null);
    this.historique.set([]);
    this.paiementPour.set(commerce);
    const formule: FormuleAbonnement = commerce.formule ?? 'MENSUELLE';
    this.paiement.set({
      formule,
      montant: this.prixDe(formule),
      moyen: 'MOBILE_MONEY',
      reference: '',
      payeLe: new Date().toISOString().slice(0, 10),
    });
    this.abonnements.paiements(commerce.id).subscribe({
      next: (liste) => this.historique.set(liste),
      error: () => undefined,
    });
  }

  protected changerPaiement(champ: string, valeur: unknown): void {
    this.paiement.update((p) => {
      const suivant = { ...p, [champ]: valeur };
      // Changer de formule change le prix attendu, sauf si l'editeur l'a deja corrige a la main.
      if (champ === 'formule' && p.montant === this.prixDe(p.formule)) {
        suivant.montant = this.prixDe(valeur as FormuleAbonnement);
      }
      return suivant;
    });
  }

  protected enregistrerLePaiement(): void {
    const commerce = this.paiementPour();
    const p = this.paiement();
    if (!commerce?.id || this.paiementEnCours() || p.montant == null || p.montant < 0) {
      return;
    }
    this.paiementEnCours.set(true);
    this.erreurPaiement.set(null);
    this.abonnements
      .enregistrerPaiement(commerce.id, {
        formule: p.formule,
        montant: p.montant,
        moyen: p.moyen,
        reference: p.reference.trim() || null,
        payeLe: p.payeLe || null,
      })
      .subscribe({
        next: (rendu) => {
          const ligne = rendu as CommerceDto;
          this.paiementEnCours.set(false);
          this.paiementPour.set(null);
          this.commerces.update((liste) => liste.map((c) => (c.id === ligne.id ? ligne : c)));
          this.service.resume().subscribe({ next: (r) => this.resume.set(r) });
          this.snack.open(`Paiement enregistré : ${ligne.nom} court jusqu’au ${ligne.abonnementEcheance}.`, 'Fermer', {
            duration: 6000,
          });
        },
        error: (echec: unknown) => {
          this.paiementEnCours.set(false);
          this.erreurPaiement.set(messageDErreur(echec, 'Le paiement n’a pas pu être enregistré.'));
        },
      });
  }

  protected ouvrirLesReglages(): void {
    this.erreurReglages.set(null);
    this.reglagesOuverts.set(true);
  }

  protected changerReglage(champ: keyof Reglages, valeur: unknown): void {
    this.reglages.update((r) => ({ ...r, [champ]: valeur === '' ? null : valeur }));
  }

  protected enregistrerLesReglages(): void {
    if (this.reglagesEnCours()) {
      return;
    }
    this.reglagesEnCours.set(true);
    this.erreurReglages.set(null);
    this.abonnements.modifierReglages(this.reglages()).subscribe({
      next: (r) => {
        this.reglages.set(r);
        this.reglagesEnCours.set(false);
        this.reglagesOuverts.set(false);
        this.snack.open('Tarifs et instructions de paiement enregistrés.', 'Fermer', { duration: 4000 });
      },
      error: (echec: unknown) => {
        this.reglagesEnCours.set(false);
        this.erreurReglages.set(messageDErreur(echec, 'Les réglages n’ont pas pu être enregistrés.'));
      },
    });
  }

  protected ouvrirLeFormulaire(): void {
    this.brouillon.set(brouillonVierge());
    this.erreurInscription.set(null);
    this.formulaireOuvert.set(true);
  }

  protected changerEntreprise(champ: string, valeur: unknown): void {
    this.brouillon.update((b) => ({ ...b, entreprise: { ...b.entreprise, [champ]: valeur } }));
  }

  protected changerAdresseEntreprise(champ: string, valeur: string): void {
    this.brouillon.update((b) => ({
      ...b,
      entreprise: { ...b.entreprise, adresse: { ...b.entreprise.adresse, [champ]: valeur } },
    }));
  }

  protected changerGerant(champ: string, valeur: unknown): void {
    this.brouillon.update((b) => ({
      ...b,
      administrateur: { ...b.administrateur, [champ]: valeur },
    }));
  }

  /**
   * Tout ce que le serveur exigera, verifié ici pour ne pas faire l'aller-retour pour rien.
   *
   * Six champs, et c'est tout ce qu'il faut : de quoi identifier le commerce, de quoi rappeler
   * son gérant, et de quoi le laisser entrer. Le reste — registre de commerce, NIU, adresse
   * complète, TVA — appartient au commerçant et se renseigne dans « Le magasin ».
   */
  protected readonly inscriptionComplete = computed(() => {
    const b = this.brouillon();
    const e = b.entreprise;
    const g = b.administrateur;
    return Boolean(e.nom && e.tel && g.nom && g.username && g.email && g.motdepasse);
  });

  protected inscrire(): void {
    if (this.inscriptionEnCours() || !this.inscriptionComplete()) {
      return;
    }
    this.inscriptionEnCours.set(true);
    this.erreurInscription.set(null);
    const brouillon = this.brouillon();
    this.service
      .inscrire(brouillon)
      .subscribe({
        next: (inscrite) => {
          this.inscriptionEnCours.set(false);
          this.formulaireOuvert.set(false);
          this.charger();
          this.snack.open(
            `${inscrite.nom} est inscrit. Ses accès partent par courriel à ${brouillon.administrateur.email}.`,
            'Fermer',
            { duration: 8000 },
          );
        },
        error: (echec: unknown) => {
          this.inscriptionEnCours.set(false);
          // Le message du serveur, tel quel : il nomme le champ en cause, ou dit que
          // l'identifiant est déjà pris. Un texte générique effacerait la seule information utile.
          this.erreurInscription.set(
            messageDErreur(echec, 'Le commerce n’a pas pu être inscrit.'),
          );
        },
      });
  }
}
