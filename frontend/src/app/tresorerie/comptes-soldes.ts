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
import { RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { EnTetePage, EtatVide, Section, Tuile } from '../design';
import { messageDErreur } from '../noyau/erreurs';
import { MODES_DE_REGLEMENT, ModeReglement, XEN, libelleDuMode } from '../noyau/reglements';
import { ouNul } from '../personnel/personnel.service';
import { iso } from '../rapports/periodes';
import { Compte, Operation, TYPES_DE_COMPTE, Tresorerie, TypeCompte, TypeOperation, VueComptes, typeDeCompte } from './tresorerie.service';

const OPERATIONS: { code: TypeOperation; libelle: string; aide: string }[] = [
  { code: 'TRANSFERT', libelle: 'Transférer entre deux comptes', aide: 'Par exemple, de l’argent de la caisse déposé à la banque sans passer par « Ma caisse ».' },
  { code: 'APPORT', libelle: 'Argent apporté (propriétaire, prêt)', aide: 'Ce n’est pas une vente : le bénéfice ne change pas.' },
  { code: 'RETRAIT', libelle: 'Argent retiré (propriétaire, remboursement de prêt)', aide: 'Ce n’est pas une dépense : le bénéfice ne change pas.' },
  { code: 'ETAT', libelle: 'Impôts ou CNPS payés', aide: 'La TVA, les acomptes d’impôt, les cotisations. Le bilan les compte déjà : ici, seul le solde baisse.' },
  { code: 'AJUSTEMENT', libelle: 'Corriger le solde', aide: 'Vous avez recompté et le compte ne tombe pas juste. Mettez un montant négatif s’il manque de l’argent.' },
];

/** Ou est l'argent du commerce, et combien il en reste a chaque endroit. */
@Component({
  selector: 'app-comptes-soldes',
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
  templateUrl: './comptes-soldes.html',
})
export class ComptesSoldes implements OnInit {
  private readonly service = inject(Tresorerie);
  private readonly snack = inject(MatSnackBar);

  protected readonly types = TYPES_DE_COMPTE;
  protected readonly typeDeCompte = typeDeCompte;
  protected readonly operations = OPERATIONS;
  protected readonly moyens = [...MODES_DE_REGLEMENT, XEN];
  protected readonly moyen = libelleDuMode;
  protected readonly aujourdhui = iso(new Date());

  protected readonly vue = signal<VueComptes | null>(null);
  protected readonly saisie = signal<Compte | null>(null);
  protected readonly operation = signal<Operation | null>(null);
  protected readonly erreur = signal<string | null>(null);
  protected readonly envoi = signal(false);
  protected readonly voirFermes = signal(false);

  protected readonly ouverts = computed(() => (this.vue()?.comptes ?? []).filter((c) => !c.ferme));
  protected readonly fermes = computed(() => (this.vue()?.comptes ?? []).filter((c) => c.ferme));

  ngOnInit(): void {
    this.charger();
  }

  protected nouveau(type: TypeCompte): void {
    const t = typeDeCompte(type);
    const dejaPris = new Set(this.ouverts().flatMap((c) => c.recoit));
    this.erreur.set(null);
    this.operation.set(null);
    this.saisie.set({
      id: null,
      nom: type === 'CAISSE' ? 'Caisse' : null,
      type,
      numero: null,
      soldeDepart: null,
      depuis: this.aujourdhui,
      ferme: false,
      recoit: type === 'AUTRE' ? [] : t.moyens.filter((m) => !dejaPris.has(m)),
      solde: null,
    });
  }

  protected corriger(c: Compte): void {
    this.erreur.set(null);
    this.operation.set(null);
    this.saisie.set({ ...c, recoit: [...c.recoit] });
  }

  /** Le compte qui recoit deja ce moyen : cocher ici le lui retire, a partir d'aujourd'hui. */
  protected dejaRecu(m: ModeReglement, c: Compte): string | null {
    return this.ouverts().find((x) => x.id !== c.id && x.recoit.includes(m))?.nom ?? null;
  }

  protected basculer(c: Compte, m: ModeReglement, coche: boolean): void {
    c.recoit = coche ? [...c.recoit, m] : c.recoit.filter((x) => x !== m);
  }

  protected enregistrer(c: Compte): void {
    this.lancer(this.service.enregistrerCompte({ ...c, nom: ouNul(c.nom), numero: ouNul(c.numero) }), 'Compte enregistré.');
  }

  protected fermer(c: Compte, fermer: boolean): void {
    this.lancer(this.service.fermer(c.id!, fermer), fermer ? 'Compte fermé.' : 'Compte rouvert.');
  }

  protected nouvelleOperation(): void {
    this.erreur.set(null);
    this.saisie.set(null);
    this.operation.set({
      id: null,
      type: this.ouverts().length > 1 ? 'TRANSFERT' : 'APPORT',
      jour: this.aujourdhui,
      idCompte: this.ouverts()[0]?.id ?? null,
      idCompteDestination: this.ouverts()[1]?.id ?? null,
      montant: null,
      motif: null,
      reference: null,
    });
  }

  protected aide(code: TypeOperation): string {
    return OPERATIONS.find((o) => o.code === code)!.aide;
  }

  protected noter(o: Operation): void {
    this.lancer(
      this.service.noter({ ...o, idCompteDestination: o.type === 'TRANSFERT' ? o.idCompteDestination : null, motif: ouNul(o.motif), reference: ouNul(o.reference) }),
      'Opération notée.',
    );
  }

  private lancer(appel: Observable<unknown>, message: string): void {
    this.envoi.set(true);
    this.erreur.set(null);
    appel.subscribe({
      next: () => {
        this.envoi.set(false);
        this.saisie.set(null);
        this.operation.set(null);
        this.snack.open(message, 'Fermer', { duration: 3000 });
        this.charger();
      },
      error: (echec: unknown) => {
        this.envoi.set(false);
        this.erreur.set(messageDErreur(echec, 'L’enregistrement a échoué.'));
      },
    });
  }

  private charger(): void {
    this.service.comptes().subscribe({
      next: (v) => this.vue.set(v),
      error: (echec: unknown) => this.erreur.set(messageDErreur(echec, 'Les comptes n’ont pas pu être chargés.')),
    });
  }
}
