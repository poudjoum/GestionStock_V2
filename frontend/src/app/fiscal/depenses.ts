import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { EnTetePage, EtatVide, Section, Tuile } from '../design';
import { messageDErreur } from '../noyau/erreurs';
import { MODES_DE_REGLEMENT, XEN, libelleDuMode } from '../noyau/reglements';
import { jourLisible, ouNul } from '../personnel/personnel.service';
import { iso } from '../rapports/periodes';
import { Compte, Tresorerie } from '../tresorerie/tresorerie.service';
import { CategorieDepense, Depense, Fiscal, tvaComprise } from './fiscal.service';

/** Ce que le commerce paie hors du tiroir-caisse : le loyer, la banque, une facture par virement. */
@Component({
  selector: 'app-depenses',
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
    Tuile,
  ],
  templateUrl: './depenses.html',
})
export class DepensesEcran implements OnInit {
  private readonly service = inject(Fiscal);
  private readonly tresorerie = inject(Tresorerie);
  private readonly snack = inject(MatSnackBar);

  protected readonly jour = jourLisible;
  protected readonly moyen = libelleDuMode;
  protected readonly moyens = [...MODES_DE_REGLEMENT, XEN];
  protected readonly aujourdhui = iso(new Date());
  protected readonly mois = signal(this.aujourdhui.slice(0, 7));
  protected readonly categories = signal<CategorieDepense[]>([]);
  protected readonly depenses = signal<Depense[] | null>(null);
  /** La TVA ne se demande qu'au reel : a l'IGS, elle ne se recupere jamais. */
  protected readonly reel = signal(false);
  protected readonly comptes = signal<Compte[]>([]);
  protected readonly saisie = signal<Depense | null>(null);
  protected readonly aSupprimer = signal<number | null>(null);
  protected readonly erreur = signal<string | null>(null);
  protected readonly envoi = signal(false);

  protected readonly total = computed(() => this.somme((d) => d.montantTtc ?? 0));
  protected readonly tva = computed(() => this.somme((d) => d.tvaDeductible ?? 0));

  ngOnInit(): void {
    this.service.categories().subscribe({ next: (c) => this.categories.set(c), error: () => undefined });
    this.service.reglages().subscribe({ next: (r) => this.reel.set(r.regime === 'REEL'), error: () => undefined });
    this.tresorerie.comptes().subscribe({ next: (v) => this.comptes.set(v.comptes.filter((c) => !c.ferme)), error: () => undefined });
    this.charger();
  }

  protected changerMois(mois: string): void {
    if (mois) {
      this.mois.set(mois);
      this.charger();
    }
  }

  protected nouvelle(): void {
    const ici = this.mois();
    this.saisie.set({
      id: null,
      jour: this.aujourdhui.startsWith(ici) ? this.aujourdhui : `${ici}-01`,
      categorie: 'LOYER',
      libelle: null,
      fournisseur: null,
      niuFournisseur: null,
      montantTtc: null,
      montantTva: null,
      moyen: 'ESPECES',
      reference: null,
      factureElectronique: false,
      tvaDeductible: null,
      moisTva: null,
      tvaRefusee: null,
      idCompte: null,
      idFactureFournisseur: null,
    });
  }

  protected corriger(d: Depense): void {
    this.erreur.set(null);
    this.saisie.set({ ...d });
  }

  protected calculerTva(d: Depense): void {
    d.montantTva = tvaComprise(d.montantTtc);
  }

  protected libelle(code: string): string {
    return this.categories().find((c) => c.code === code)?.libelle ?? code;
  }

  protected aide(code: string): string | null {
    if (code === 'MARCHANDISES') {
      return 'Ne diminue pas le bénéfice ici : le prix d’achat compte le jour où l’article est vendu.';
    }
    return code === 'MATERIEL' ? 'Ne diminue pas le bénéfice du mois : le matériel sert plusieurs années. Votre comptable le répartit.' : null;
  }

  protected enregistrer(d: Depense): void {
    this.envoi.set(true);
    this.erreur.set(null);
    this.service
      .enregistrerDepense({
        ...d,
        libelle: ouNul(d.libelle),
        fournisseur: ouNul(d.fournisseur),
        niuFournisseur: ouNul(d.niuFournisseur),
        reference: ouNul(d.reference),
      })
      .subscribe({
        next: (rendue) => {
          this.envoi.set(false);
          this.saisie.set(null);
          this.mois.set(rendue.jour.slice(0, 7));
          this.charger();
          this.snack.open(
            rendue.tvaRefusee ? `Dépense notée. TVA non récupérable : ${rendue.tvaRefusee}.` : 'Dépense notée.',
            'Fermer',
            { duration: rendue.tvaRefusee ? 8000 : 3000 },
          );
        },
        error: (echec: unknown) => this.echouer(echec, 'La dépense n’a pas pu être notée.'),
      });
  }

  protected supprimer(id: number): void {
    this.envoi.set(true);
    this.erreur.set(null);
    this.aSupprimer.set(null);
    this.service.supprimerDepense(id).subscribe({
      next: () => {
        this.envoi.set(false);
        this.charger();
      },
      error: (echec: unknown) => this.echouer(echec, 'La dépense n’a pas pu être supprimée.'),
    });
  }

  private charger(): void {
    const [an, m] = this.mois().split('-').map(Number);
    this.service.depenses(`${this.mois()}-01`, iso(new Date(an, m, 0))).subscribe({
      next: (liste) => this.depenses.set(liste),
      error: (echec: unknown) => this.erreur.set(messageDErreur(echec, 'Les dépenses n’ont pas pu être chargées.')),
    });
  }

  private echouer(echec: unknown, repli: string): void {
    this.envoi.set(false);
    this.erreur.set(messageDErreur(echec, repli));
  }

  private somme(valeur: (d: Depense) => number): number {
    return (this.depenses() ?? []).reduce((s, d) => s + valeur(d), 0);
  }
}
