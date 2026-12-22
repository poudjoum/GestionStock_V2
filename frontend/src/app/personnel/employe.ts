import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { DecimalPipe, NgTemplateOutlet } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { EnTetePage, OptionSelecteur, Section, Selecteur, Statut } from '../design';
import { messageDErreur } from '../noyau/erreurs';
import { Session } from '../noyau/session';
import { Sites } from '../noyau/sites';
import { SalaireEmploye } from '../paie/salaire-employe';
import { iso } from '../rapports/periodes';
import { SaisieAbsence } from './saisie-absence';
import {
  Conge,
  Contrat,
  Dossier,
  Employe,
  Membre,
  LIBELLE_CONGE,
  LIBELLE_CONTRAT,
  LIBELLE_SORTIE,
  MotifSortie,
  Personnel,
  TypeContrat,
  jourLisible,
  ouNul,
  posteDe,
} from './personnel.service';

type Onglet = 'dossier' | 'contrat' | 'conges' | 'salaire';

function dossierVierge(): Dossier {
  return {
    matricule: null, nom: '', prenoms: null, sexe: null, dateNaissance: null, lieuNaissance: null, numeroCni: null,
    numeroCnps: null, niu: null, telephone: null, email: null, adresse: null, situation: null, contactUrgence: null,
    idSite: null, enfants: [], embauche: iso(new Date()), congesReprise: null, congesRepriseLe: null,
    carteInvaliditeAu: null, premierEmploiLe: null, contrat: null,
  };
}

function contratVierge(): Contrat {
  return { type: 'CDI', debut: null, fin: null, finEssai: null, poste: '', categorie: null, echelon: null, heuresHebdo: 40 };
}

/**
 * Le dossier d'un employe, ou sa creation (`/personnel/nouveau`).
 *
 * Le salaire est un onglet a part, servi par une autre route du serveur : le gerant tient le reste
 * du dossier sans jamais recevoir un montant.
 */
@Component({
  selector: 'app-employe',
  imports: [
    DecimalPipe,
    FormsModule,
    NgTemplateOutlet,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    EnTetePage,
    Section,
    Selecteur,
    Statut,
    SaisieAbsence,
    SalaireEmploye,
  ],
  templateUrl: './employe.html',
})
export class EmployeEcran implements OnInit {
  private readonly service = inject(Personnel);
  private readonly session = inject(Session);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  protected readonly sites = inject(Sites);

  protected readonly typesDeContrat = LIBELLE_CONTRAT;
  protected readonly contratsPossibles = Object.keys(LIBELLE_CONTRAT) as TypeContrat[];
  protected readonly typesDeConge = LIBELLE_CONGE;
  protected readonly motifs = LIBELLE_SORTIE;
  protected readonly motifsPossibles = Object.keys(LIBELLE_SORTIE) as MotifSortie[];
  protected readonly situations = [
    ['CELIBATAIRE', 'Célibataire'],
    ['MARIE', 'Marié(e)'],
    ['DIVORCE', 'Divorcé(e)'],
    ['VEUF', 'Veuf ou veuve'],
  ];
  protected readonly jour = jourLisible;

  protected readonly employe = signal<Employe | null>(null);
  protected readonly nouveau = signal(false);
  /** Le membre de l'equipe dont on cree le dossier (`?compte=`). */
  protected readonly membre = signal<Membre | null>(null);
  protected readonly absences = signal<Conge[]>([]);
  protected readonly onglet = signal<Onglet>('dossier');
  protected readonly erreur = signal<string | null>(null);
  protected readonly erreurSaisie = signal<string | null>(null);
  protected readonly envoi = signal(false);

  /** Les saisies en cours. Des objets simples : chaque champ y ecrit, l'enregistrement les envoie. */
  protected d: Dossier = dossierVierge();
  protected k: Contrat = contratVierge();
  protected contratOuvert = false;
  protected sortie: { date: string; motif: MotifSortie } = { date: iso(new Date()), motif: 'DEMISSION' };
  protected sortieOuverte = false;

  protected readonly peutEcrire = computed(() =>
    this.session.roles().some((r) => r === 'ROLE_ADMIN' || r === 'ROLE_MANAGER'),
  );
  protected readonly voitLesSalaires = computed(() =>
    this.session.roles().some((r) => r === 'ROLE_ADMIN' || r === 'ROLE_COMPTABLE'),
  );
  protected readonly onglets = computed<OptionSelecteur<Onglet>[]>(() => [
    { valeur: 'dossier', libelle: 'Dossier' },
    { valeur: 'contrat', libelle: 'Contrat' },
    { valeur: 'conges', libelle: 'Congés' },
    ...(this.voitLesSalaires() ? [{ valeur: 'salaire' as const, libelle: 'Salaire et avances' }] : []),
  ]);
  protected readonly resume = computed(() => {
    const e = this.employe();
    const ans = e?.anciennete ?? 0;
    return e
      ? `${e.matricule} · ${e.contrat?.poste ?? 'Sans contrat'} · ${ans === 0 ? 'moins d’un an' : ans === 1 ? '1 an' : ans + ' ans'} d’ancienneté`
      : 'L’identité, puis le contrat. Le salaire se fixe ensuite.';
  });
  protected readonly soldeLisible = computed(() => {
    const c = this.employe()?.conges;
    const n = (x: number) => x.toLocaleString('fr-FR', { maximumFractionDigits: 1 });
    return c ? `Reste ${n(c.solde)} j : ${n(c.acquis)} acquis, ${n(c.pris)} pris` : null;
  });
  protected readonly liste = computed(() => (this.employe() ? [this.employe()!] : []));

  ngOnInit(): void {
    const id = this.route.snapshot.paramMap.get('id');
    if (!id) {
      const compte = Number(this.route.snapshot.queryParamMap.get('compte'));
      if (compte) {
        this.reprendre(compte);
      } else {
        this.nouveau.set(true);
      }
      return;
    }
    const onglet = this.route.snapshot.queryParamMap.get('onglet') as Onglet | null;
    if (onglet && this.onglets().some((o) => o.valeur === onglet)) {
      this.onglet.set(onglet);
    }
    this.service.employe(Number(id)).subscribe({
      next: (e) => {
        this.poser(e);
        this.lireLesAbsences();
      },
      error: (echec: unknown) => this.erreur.set(messageDErreur(echec, 'Ce dossier n’a pas pu être ouvert.')),
    });
  }

  /** Le compte donne ce qu'il sait ; l'embauche reste vide, car celle d'aujourd'hui serait fausse. */
  private reprendre(compte: number): void {
    this.service.equipeSansDossier().subscribe({
      next: (membres) => {
        const m = membres.find((x) => x.idUtilisateur === compte);
        if (!m) {
          this.erreur.set('Ce membre de l’équipe a déjà un dossier, ou son compte est fermé.');
          return;
        }
        this.d = {
          ...dossierVierge(), nom: m.nom ?? '', prenoms: m.prenoms, telephone: m.telephone, email: m.email,
          adresse: m.adresse, dateNaissance: m.dateNaissance, idSite: m.idSite, embauche: null,
        };
        this.k = { ...contratVierge(), poste: posteDe(m.roles) };
        this.membre.set(m);
        this.nouveau.set(true);
      },
      error: (echec: unknown) => this.erreur.set(messageDErreur(echec, 'L’équipe n’a pas pu être lue.')),
    });
  }

  protected detacher(): void {
    const id = this.employe()?.id;
    if (id) {
      this.envoyer(this.service.detacher(id), 'Compte détaché du dossier.');
    }
  }

  private poser(e: Employe): void {
    this.employe.set(e);
    this.d = { ...e, enfants: [...e.enfants], contrat: null };
    this.contratOuvert = false;
    this.sortieOuverte = false;
  }

  /** Les absences de l'annee ecoulee et de celle qui vient. */
  private lireLesAbsences(): void {
    const id = this.employe()?.id;
    const an = new Date().getFullYear();
    this.service.conges(`${an - 1}-01-01`, `${an + 1}-12-31`).subscribe({
      next: (liste) => this.absences.set(liste.filter((c) => c.idEmploye === id).reverse()),
      error: () => undefined,
    });
  }

  protected relire(): void {
    const id = this.employe()?.id;
    if (id) {
      this.service.employe(id).subscribe({ next: (e) => this.employe.set(e), error: () => undefined });
      this.lireLesAbsences();
    }
  }

  protected enregistrer(): void {
    const d = this.d;
    const corps: Dossier = {
      matricule: ouNul(d.matricule), nom: d.nom.trim(), prenoms: ouNul(d.prenoms), sexe: d.sexe,
      dateNaissance: d.dateNaissance || null, lieuNaissance: ouNul(d.lieuNaissance), numeroCni: ouNul(d.numeroCni),
      numeroCnps: ouNul(d.numeroCnps), niu: ouNul(d.niu), telephone: ouNul(d.telephone), email: ouNul(d.email),
      adresse: ouNul(d.adresse), situation: d.situation, contactUrgence: ouNul(d.contactUrgence), idSite: d.idSite,
      enfants: d.enfants.filter(Boolean), embauche: d.embauche || null, congesReprise: d.congesReprise,
      congesRepriseLe: d.congesRepriseLe || null, carteInvaliditeAu: d.carteInvaliditeAu || null,
      premierEmploiLe: d.premierEmploiLe || null, contrat: this.nouveau() ? contratAEnvoyer(this.k) : null,
    };
    const cree = this.nouveau();
    this.envoyer(this.service.enregistrer(this.employe()?.id ?? null, corps, this.membre()?.idUtilisateur ?? null), 'Dossier enregistré.', (e) => {
      if (cree) {
        // La suite logique : fixer le salaire, pour qui y a droit.
        void this.router.navigate(['/personnel', e.id], {
          replaceUrl: true,
          queryParams: this.voitLesSalaires() ? { onglet: 'salaire' } : {},
        });
      }
    });
  }

  protected ouvrirContrat(c: Contrat | null): void {
    this.k = c ? { ...c } : { ...contratVierge(), poste: this.employe()?.contrat?.poste ?? '', debut: iso(new Date()) };
    this.erreurSaisie.set(null);
    this.contratOuvert = true;
  }

  protected enregistrerContrat(): void {
    const id = this.employe()?.id;
    if (id) {
      this.envoyer(this.service.enregistrerContrat(id, contratAEnvoyer(this.k)), 'Contrat enregistré.');
    }
  }

  protected partir(): void {
    const id = this.employe()?.id;
    if (id) {
      this.envoyer(this.service.partir(id, this.sortie.date, this.sortie.motif), 'Départ enregistré.');
    }
  }

  protected revenir(): void {
    const id = this.employe()?.id;
    if (id) {
      this.envoyer(this.service.revenir(id), 'Départ annulé.');
    }
  }

  protected annulerAbsence(c: Conge): void {
    this.envoi.set(true);
    this.erreurSaisie.set(null);
    this.service.annulerAbsence(c.id).subscribe({
      next: () => {
        this.envoi.set(false);
        this.relire();
      },
      error: (echec: unknown) => {
        this.envoi.set(false);
        this.erreurSaisie.set(messageDErreur(echec, 'L’absence n’a pas pu être annulée.'));
      },
    });
  }

  private envoyer(
    appel: ReturnType<Personnel['employe']>,
    message: string,
    ensuite?: (e: Employe) => void,
  ): void {
    if (this.envoi()) {
      return;
    }
    this.envoi.set(true);
    this.erreurSaisie.set(null);
    appel.subscribe({
      next: (e) => {
        this.envoi.set(false);
        this.poser(e);
        this.snack.open(message, 'Fermer', { duration: 3000 });
        ensuite?.(e);
      },
      error: (echec: unknown) => {
        this.envoi.set(false);
        this.erreurSaisie.set(messageDErreur(echec, 'L’enregistrement a échoué.'));
      },
    });
  }
}

function contratAEnvoyer(k: Contrat): Contrat {
  return {
    ...k,
    debut: k.debut || null,
    fin: k.type === 'CDI' ? null : k.fin || null,
    finEssai: k.finEssai || null,
    poste: k.poste.trim(),
    categorie: ouNul(k.categorie),
    echelon: ouNul(k.echelon),
  };
}
