import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { EnTetePage, EtatVide, Section, Statut, Tuile } from '../design';
import { CategorieDepense, tvaComprise } from '../fiscal/fiscal.service';
import { messageDErreur } from '../noyau/erreurs';
import { libelleDuMode } from '../noyau/reglements';
import { jourLisible, ouNul } from '../personnel/personnel.service';
import { iso } from '../rapports/periodes';
import { Repertoire, Tiers } from '../repertoire/repertoire.service';
import {
  AFacturer,
  Compte,
  FactureFournisseur,
  PaiementFournisseur,
  RetenueAReverser,
  RetenueSource,
  Tiroir,
  Tresorerie,
  VueFactures,
  calculerRetenue,
  especesAConfirmer,
  typeDeCompte,
} from './tresorerie.service';

/** Ce que le commerce doit a ses fournisseurs : noter la facture, la payer, garder la retenue. */
@Component({
  selector: 'app-factures-fournisseurs',
  imports: [
    DecimalPipe,
    FormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    RouterLink,
    EnTetePage,
    EtatVide,
    Section,
    Statut,
    Tuile,
  ],
  templateUrl: './factures-fournisseurs.html',
})
export class FacturesFournisseurs implements OnInit {
  private readonly service = inject(Tresorerie);
  private readonly repertoire = inject(Repertoire);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);

  protected readonly jour = jourLisible;
  protected readonly moyen = libelleDuMode;
  protected readonly retenueDe = calculerRetenue;
  protected readonly aujourdhui = iso(new Date());

  protected readonly vue = signal<VueFactures | null>(null);
  protected readonly categories = signal<CategorieDepense[]>([]);
  protected readonly fournisseurs = signal<Tiers[]>([]);
  protected readonly comptes = signal<Compte[]>([]);
  protected readonly tiroirs = signal<Tiroir[]>([]);
  protected readonly payees = signal(false);
  protected readonly recherche = signal('');
  protected readonly saisie = signal<FactureFournisseur | null>(null);
  protected readonly ouverte = signal<number | null>(null);
  protected readonly paiement = signal<PaiementFournisseur | null>(null);
  protected readonly aSupprimer = signal<string | null>(null);
  protected readonly choisies = signal<ReadonlySet<number>>(new Set());
  protected readonly reversement = signal<{ r: RetenueAReverser; idCompte: number | null; jour: string; reference: string | null } | null>(null);
  protected readonly erreur = signal<string | null>(null);
  protected readonly envoi = signal(false);

  protected readonly factures = computed(() => {
    const q = this.recherche().trim().toLowerCase();
    return (this.vue()?.factures ?? []).filter((f) => !q || `${f.fournisseur} ${f.numero ?? ''} ${f.codeCommande ?? ''} ${f.libelle ?? ''}`.toLowerCase().includes(q));
  });

  ngOnInit(): void {
    this.service.categories().subscribe({ next: (c) => this.categories.set(c), error: () => undefined });
    this.repertoire.lister('fournisseur', '', 0, 500).subscribe({ next: (p) => this.fournisseurs.set(p.content ?? []), error: () => undefined });
    this.chargerComptes();
    this.charger();
    // Venu d'une commande : sa facture s'ouvre deja remplie.
    const commande = Number(this.route.snapshot.queryParamMap.get('commande'));
    if (commande) {
      this.service.proposition(commande).subscribe({
        next: (a) => this.facturer(a),
        error: (echec: unknown) => this.erreur.set(messageDErreur(echec, 'Cette commande n’a pas pu être lue.')),
      });
      void this.router.navigate([], { queryParams: {}, replaceUrl: true });
    }
  }

  // --- Noter une facture -------------------------------------------------------------------

  protected nouvelle(): void {
    this.ouvrirSaisie({ categorie: 'LOYER', retenue: 'LOYER' });
  }

  protected facturer(a: AFacturer): void {
    this.ouvrirSaisie({
      categorie: 'MARCHANDISES',
      idCommande: a.idCommande,
      codeCommande: a.code,
      idFournisseur: a.idFournisseur,
      fournisseur: a.fournisseur,
      montantTtc: a.montant,
      libelle: `Commande ${a.code}`,
      niuFournisseur: this.niuConnu(a.idFournisseur),
    });
  }

  protected corriger(f: FactureFournisseur): void {
    this.erreur.set(null);
    this.saisie.set({ ...f });
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }

  protected changerFournisseur(f: FactureFournisseur): void {
    f.niuFournisseur ||= this.niuConnu(f.idFournisseur);
  }

  /** La retenue suit la nature de la facture : la loi en demande une sur les loyers et les honoraires. */
  protected changerCategorie(f: FactureFournisseur): void {
    f.retenue = f.categorie === 'LOYER' ? 'LOYER' : f.categorie === 'HONORAIRES' && this.vue()?.honorairesARetenir ? 'HONORAIRES' : 'AUCUNE';
  }

  protected calculerTva(f: FactureFournisseur): void {
    f.montantTva = tvaComprise((f.montantTtc ?? 0) - (f.precompte ?? 0));
  }

  protected enregistrer(f: FactureFournisseur): void {
    this.lancer(
      this.service.enregistrerFacture({
        ...f,
        numero: ouNul(f.numero),
        libelle: ouNul(f.libelle),
        niuFournisseur: ouNul(f.niuFournisseur),
        echeance: f.echeance || null,
      }),
      (rendue) => {
        this.saisie.set(null);
        this.ouverte.set((rendue as FactureFournisseur).id);
        this.snack.open('Facture notée.', 'Fermer', { duration: 3000 });
        this.charger();
      },
    );
  }

  protected supprimer(f: FactureFournisseur): void {
    this.lancer(this.service.supprimerFacture(f.id!), () => {
      this.ouverte.set(null);
      this.charger();
    });
  }

  // --- La reprise des anciennes commandes --------------------------------------------------

  protected choisir(id: number, oui: boolean): void {
    const n = new Set(this.choisies());
    if (oui) {
      n.add(id);
    } else {
      n.delete(id);
    }
    this.choisies.set(n);
  }

  protected toutChoisir(oui: boolean): void {
    this.choisies.set(new Set(oui ? (this.vue()?.aFacturer ?? []).map((a) => a.idCommande) : []));
  }

  protected reprendre(dejaPayees: boolean): void {
    const n = this.choisies().size;
    this.lancer(this.service.reprendre([...this.choisies()], dejaPayees), () => {
      this.choisies.set(new Set());
      this.snack.open(dejaPayees ? `${n} commande(s) notée(s) déjà payée(s).` : `${n} facture(s) à payer.`, 'Fermer', { duration: 4000 });
      this.charger();
    });
  }

  // --- Payer -------------------------------------------------------------------------------

  protected ouvrir(f: FactureFournisseur): void {
    this.paiement.set(null);
    this.aSupprimer.set(null);
    this.ouverte.set(this.ouverte() === f.id ? null : f.id);
  }

  protected payer(f: FactureFournisseur): void {
    const compte = this.comptes().find((c) => c.type === 'BANQUE') ?? this.comptes()[0];
    this.erreur.set(null);
    this.paiement.set({
      id: null,
      idCompte: compte?.id ?? null,
      compte: null,
      jour: this.aujourdhui,
      montant: f.reste,
      moyen: compte ? typeDeCompte(compte.type).moyens[0] : null,
      reference: null,
      idSession: null,
      confirme: false,
      duTiroir: false,
    });
    this.service.tiroirs().subscribe({ next: (t) => this.tiroirs.set(t), error: () => undefined });
  }

  protected compteDe(p: PaiementFournisseur): Compte | undefined {
    return this.comptes().find((c) => c.id === p.idCompte);
  }

  protected moyensDe(p: PaiementFournisseur) {
    const c = this.compteDe(p);
    return c ? typeDeCompte(c.type).moyens : [];
  }

  protected changerCompte(p: PaiementFournisseur): void {
    p.moyen = this.moyensDe(p)[0] ?? null;
    p.idSession = null;
    p.confirme = false;
  }

  protected aConfirmer(f: FactureFournisseur, p: PaiementFournisseur): boolean {
    return especesAConfirmer(f, p.moyen, this.vue()?.regime ?? null);
  }

  protected validerPaiement(f: FactureFournisseur, p: PaiementFournisseur): void {
    this.lancer(this.service.payer(f.id!, { ...p, reference: ouNul(p.reference), idSession: p.jour === this.aujourdhui && p.moyen === 'ESPECES' ? p.idSession : null }), () => {
      this.paiement.set(null);
      this.snack.open('Paiement noté.', 'Fermer', { duration: 3000 });
      this.charger();
      this.chargerComptes();
    });
  }

  protected retirerPaiement(f: FactureFournisseur, p: PaiementFournisseur): void {
    this.lancer(this.service.retirerPaiement(f.id!, p.id!), () => {
      this.charger();
      this.chargerComptes();
    });
  }

  // --- La retenue pour les impots ----------------------------------------------------------

  protected nomRetenue(r: RetenueSource): string {
    return r === 'LOYER' ? 'Loyers (10 %)' : 'Honoraires (5,5 %)';
  }

  protected nomMois(jour: string): string {
    return new Date(`${jour}T00:00:00`).toLocaleDateString('fr-FR', { month: 'long', year: 'numeric' });
  }

  protected reverser(r: RetenueAReverser): void {
    this.reversement.set({ r, idCompte: this.comptes()[0]?.id ?? null, jour: this.aujourdhui, reference: null });
  }

  protected validerReversement(x: NonNullable<ReturnType<typeof this.reversement>>): void {
    this.lancer(this.service.reverser({ retenue: x.r.retenue, mois: x.r.mois, idCompte: x.idCompte!, jour: x.jour, reference: ouNul(x.reference) }), () => {
      this.reversement.set(null);
      this.snack.open('Versement aux impôts noté.', 'Fermer', { duration: 3000 });
      this.charger();
      this.chargerComptes();
    });
  }

  // --- Les affichages ----------------------------------------------------------------------

  protected categorie(code: string): string {
    return this.categories().find((c) => c.code === code)?.libelle ?? code;
  }

  protected etat(f: FactureFournisseur): { ton: 'ok' | 'alerte' | 'danger' | 'neutre'; icone: string; texte: string } {
    switch (f.etat) {
      case 'PAYEE':
        return { ton: 'ok', icone: 'check', texte: f.dejaPayee ? 'Payée avant le suivi' : 'Payée' };
      case 'EN_RETARD':
        return { ton: 'danger', icone: 'schedule', texte: 'En retard' };
      case 'PARTIELLE':
        return { ton: 'alerte', icone: 'hourglass_bottom', texte: 'Payée en partie' };
      default:
        return { ton: 'neutre', icone: 'schedule', texte: 'À payer' };
    }
  }

  protected basculerPayees(oui: boolean): void {
    this.payees.set(oui);
    this.charger();
  }

  private niuConnu(idFournisseur: number | null): string | null {
    return (this.vue()?.factures ?? []).find((f) => f.idFournisseur === idFournisseur && f.niuFournisseur)?.niuFournisseur ?? null;
  }

  private ouvrirSaisie(champs: Partial<FactureFournisseur>): void {
    this.erreur.set(null);
    this.saisie.set({
      id: null,
      idFournisseur: null,
      fournisseur: null,
      idCommande: null,
      codeCommande: null,
      numero: null,
      jour: this.aujourdhui,
      echeance: null,
      categorie: 'AUTRE',
      libelle: null,
      montantTtc: null,
      montantTva: null,
      precompte: null,
      niuFournisseur: null,
      factureElectronique: false,
      retenue: 'AUCUNE',
      montantRetenue: 0,
      netAPayer: 0,
      alertes: [],
      dejaPayee: false,
      paye: 0,
      reste: 0,
      etat: 'A_PAYER',
      reglements: [],
      ...champs,
    });
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }

  private charger(): void {
    this.service.factures(this.payees()).subscribe({
      next: (v) => this.vue.set(v),
      error: (echec: unknown) => this.erreur.set(messageDErreur(echec, 'Les factures n’ont pas pu être chargées.')),
    });
  }

  private chargerComptes(): void {
    this.service.comptes().subscribe({ next: (v) => this.comptes.set(v.comptes.filter((c) => !c.ferme)), error: () => undefined });
  }

  private lancer(appel: Observable<unknown>, suite: (rendu: unknown) => void): void {
    this.envoi.set(true);
    this.erreur.set(null);
    this.aSupprimer.set(null);
    appel.subscribe({
      next: (rendu) => {
        this.envoi.set(false);
        suite(rendu);
      },
      error: (echec: unknown) => {
        this.envoi.set(false);
        this.erreur.set(messageDErreur(echec, 'L’enregistrement a échoué.'));
      },
    });
  }
}
