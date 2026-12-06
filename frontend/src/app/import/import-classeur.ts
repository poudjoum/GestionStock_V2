import { Component, computed, inject, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { HttpClient, HttpContext } from '@angular/common/http';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Observable } from 'rxjs';
import { environnement } from '../../environnements/environnement';
import { RapportImport } from '../catalogue/catalogue.service';
import { DELAI } from '../noyau/intercepteur-delai';
import { messageDErreur } from '../noyau/erreurs';
import { EnTetePage, Section, Statut } from '../design';

const API = `${environnement.api}/gestiondestock/v1`;

/** Ce qu'on importe. Le meme ecran pour les trois : seuls changent les mots et l'adresse. */
export type CibleImport = 'articles' | 'clients' | 'fournisseurs';

interface Cible {
  titre: string;
  intro: string;
  colonnes: string;
  /** Le nom d'une ligne, au singulier et au pluriel : « 3 clients ». */
  unite: [string, string];
  /** L'en-tete de la colonne qui identifie une ligne refusee. */
  repere: string;
  chemin: string;
  retour: { lien: string; libelle: string };
  /** Le serveur sait-il lire un fichier qui ne suit pas le modele, colonne par colonne ? */
  correspondance?: boolean;
}

/** Une colonne du fichier depose, telle que le serveur l'a lue. */
interface ColonneLue {
  index: number;
  lettre: string;
  libelle: string;
  exemples: string[];
}

/** Ce que le serveur lit d'un classeur avant tout import. */
interface ApercuClasseur {
  feuilles: string[];
  feuille: number;
  /** Numerotee comme dans le tableur ; 0 si la feuille est vide. */
  ligneEntete: number;
  lignes: number;
  colonnes: ColonneLue[];
  proposition: Record<string, number>;
  conforme: boolean;
  /** La derniere ligne de la feuille : jusqu'ou chercher l'en-tete quand il n'a pas ete trouve. */
  derniereLigne: number;
}

/** Champ de l'article -> rang de colonne, ou null quand le fichier ne le porte pas. */
type Choix = Record<string, number | null>;

interface Champ {
  cle: string;
  libelle: string;
  aide: string;
  obligatoire?: boolean;
}

/** Les champs qu'une colonne peut alimenter, du plus utile au plus rare. */
const CHAMPS: Champ[] = [
  { cle: 'designation', libelle: 'Désignation', aide: 'Le nom de l’article.', obligatoire: true },
  { cle: 'prix_ht', libelle: 'Prix de vente', aide: 'Prix unitaire hors taxes.', obligatoire: true },
  {
    cle: 'code',
    libelle: 'Code ou code-barres',
    aide: 'Sans colonne de code, des codes ART-00001… sont attribués et l’article déjà au catalogue est reconnu à sa désignation.',
  },
  { cle: 'categorie', libelle: 'Catégorie', aide: 'Une catégorie inconnue est créée.' },
  { cle: 'prix_achat_ht', libelle: 'Prix d’achat', aide: 'Ce que l’article vous coûte, par unité.' },
  {
    cle: 'stock_initial',
    libelle: 'Stock actuel',
    aide: 'La quantité comptée aujourd’hui — le stock physique, pas celui du début du mois.',
  },
  { cle: 'seuil_alerte', libelle: 'Stock minimum', aide: 'Sous ce stock, l’article est signalé à racheter.' },
  { cle: 'unite', libelle: 'Unité', aide: 'pièce, kg, litre, mètre… Vide : à la pièce.' },
  { cle: 'taux_tva', libelle: 'Taux de TVA', aide: 'En %. Vide : pas de TVA.' },
];

const CIBLES: Record<CibleImport, Cible> = {
  articles: {
    titre: 'Importer des articles',
    intro:
      'Remplissez le modèle avec vos articles, déposez-le ici, et vérifiez ce qui va entrer avant de valider. Un article déjà présent est reconnu par son code : le réimporter le met à jour au lieu de le créer deux fois.',
    colonnes:
      'code, désignation, prix HT, taux de TVA, seuil d’alerte, catégorie, l’unité si l’article se vend au kilo, au litre ou au mètre, le prix d’achat HT, qui fait le coût de l’article tant qu’aucune commande fournisseur n’est reçue, et le stock initial — la quantité en rayon, posée une seule fois pour un article qui n’a encore aucun mouvement. Le code est celui que lira la douchette — c’est le code-barres s’il y en a un. Une seconde feuille, « Conditionnements », facultative, porte les cartons et les sacs : code de l’article, libellé, contenance, prix HT et code-barres du carton.',
    unite: ['article', 'articles'],
    repere: 'Code',
    chemin: 'articles/import',
    retour: { lien: '/articles', libelle: 'Voir le catalogue' },
    correspondance: true,
  },
  clients: {
    titre: 'Importer des clients',
    intro:
      'Votre cahier de clients, ou le fichier de votre ancien logiciel, en une fois. Un client déjà présent est reconnu par son téléphone : le réimporter met sa fiche à jour au lieu d’en créer une seconde.',
    colonnes:
      'nom, prénom, téléphone, courriel, adresse, ville, pays. Laissez le prénom vide pour une entreprise — la colonne nom porte alors sa raison sociale.',
    unite: ['client', 'clients'],
    repere: 'Nom',
    chemin: 'clients/import',
    retour: { lien: '/clients', libelle: 'Voir les clients' },
  },
  fournisseurs: {
    titre: 'Importer des fournisseurs',
    intro:
      'Tous vos fournisseurs en une fois. Un fournisseur déjà présent est reconnu par son téléphone : le réimporter met sa fiche à jour au lieu d’en créer une seconde.',
    colonnes:
      'nom, prénom, téléphone, courriel, adresse, ville, pays. Laissez le prénom vide pour une entreprise — la colonne nom porte alors sa raison sociale.',
    unite: ['fournisseur', 'fournisseurs'],
    repere: 'Nom',
    chemin: 'fournisseur/import',
    retour: { lien: '/fournisseurs', libelle: 'Voir les fournisseurs' },
  },
};

/**
 * Remplir un magasin depuis un classeur : le catalogue, les clients ou les fournisseurs.
 *
 * Ecran d'installation, pas de tous les jours : le gerant s'y assoit une fois, au debut, avec le
 * fichier de son fournisseur ou son ancien cahier. C'est le moment ou l'abonnement se joue — un
 * commerce qui doit saisir six cents articles ou deux cents clients a la main n'ouvrira jamais
 * l'application une deuxieme fois.
 *
 * D'ou le parti pris central : **on montre avant d'ecrire**. Le fichier depose est d'abord
 * analyse, le rapport s'affiche, et rien n'entre tant que le gerant n'a pas confirme. La
 * simulation et l'ecriture passent par le meme code cote serveur : ce qui est montre est donc ce
 * qui entrera, et non une estimation.
 */
@Component({
  selector: 'app-import-classeur',
  imports: [
    DecimalPipe,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatSelectModule,
    MatIconModule, MatProgressBarModule, EnTetePage, Section, Statut],
  templateUrl: './import-classeur.html',
  styleUrl: './import-classeur.css',
})
export class ImportClasseur {
  private readonly http = inject(HttpClient);
  private readonly snack = inject(MatSnackBar);

  protected readonly cible: Cible = CIBLES[(inject(ActivatedRoute).snapshot.data['cible'] as CibleImport) ?? 'articles'];

  protected readonly fichier = signal<File | null>(null);
  protected readonly rapport = signal<RapportImport | null>(null);
  protected readonly analyse = signal(false);
  protected readonly envoi = signal(false);
  protected readonly erreur = signal<string | null>(null);
  /** Survol du depot : sans retour visuel, on ne sait pas si lacher ici fera quelque chose. */
  protected readonly survole = signal(false);

  // --- la correspondance des colonnes, pour un fichier qui n'est pas le modele ----------------

  protected readonly champs = CHAMPS;
  /** La valeur de « — Aucune — » dans les listes de colonnes. */
  protected readonly aucune = -1;
  protected readonly apercu = signal<ApercuClasseur | null>(null);
  protected readonly choix = signal<Choix>({});
  /**
   * Les champs que le gerant a regles lui-meme, « — Aucune — » compris. Changer de ligne
   * d'en-tetes les respecte : seuls les autres prennent la nouvelle proposition.
   */
  private readonly regles = new Set<string>();
  /**
   * La feuille et la ligne d'en-tete que montrent les listes. A part de l'apercu : si la relecture
   * echoue, elles reviennent a celles de l'apercu en vigueur — sans quoi la liste afficherait une
   * ligne et l'import en enverrait une autre.
   */
  protected readonly feuilleAffichee = signal(0);
  protected readonly ligneAffichee = signal(0);

  /**
   * Les lignes ou l'en-tete peut se trouver : les onze du haut, et assez en dessous de celle que
   * le serveur a retenue pour qu'elle figure toujours dans la liste.
   */
  protected readonly lignesPossibles = computed(() => {
    const a = this.apercu();
    // Sans en-tete trouve, toute la feuille — dans la limite du raisonnable : un en-tete n'est pas
    // en ligne 500.
    const max = a?.ligneEntete === 0
      ? Math.min(Math.max(a.derniereLigne, 1), 200)
      : Math.max(11, (a?.ligneEntete ?? 0) + 10);
    return Array.from({ length: max }, (_, i) => i + 1);
  });

  /**
   * Le numero de la derniere demande lancee. Une reponse qui revient apres un changement de
   * colonne, de feuille ou de fichier decrit un etat qui n'est plus celui de l'ecran : elle est
   * ignoree, sans quoi le rapport affiche ne serait pas celui de l'import envoye.
   */
  private demande = 0;

  /** Le mode correspondance : un apercu lu et un fichier qui ne suit pas le modele. */
  protected readonly enCorrespondance = computed(() => {
    const a = this.apercu();
    return a !== null && !a.conforme;
  });

  /** Les colonnes donnees a plus d'un champ : une colonne ne dit qu'une chose. */
  protected readonly enDouble = computed(() => {
    const vues = new Map<number, number>();
    for (const colonne of Object.values(this.choix())) {
      if (colonne !== null && colonne !== undefined) {
        vues.set(colonne, (vues.get(colonne) ?? 0) + 1);
      }
    }
    return new Set([...vues].filter(([, n]) => n > 1).map(([colonne]) => colonne));
  });

  protected readonly manquants = computed(() =>
    CHAMPS.filter((c) => c.obligatoire && (this.choix()[c.cle] ?? null) === null).map((c) => c.libelle),
  );

  protected readonly correspondancePrete = computed(
    () => this.manquants().length === 0 && this.enDouble().size === 0,
  );

  /**
   * L'import est fait : la correspondance est figee. La retoucher effacerait le constat et
   * rouvrirait « Importer » sur le meme fichier — un second ecrit, avec d'autres colonnes, par
   * megarde. Pour recommencer, on passe par « Importer un autre fichier ».
   */
  protected readonly importe = computed(() => this.rapport()?.simulation === false);

  /** Les listes de la correspondance ne bougent ni pendant un echange avec le serveur, ni apres l'import. */
  protected readonly correspondanceFigee = computed(() => this.analyse() || this.envoi() || this.importe());

  protected readonly sansCode = computed(() => (this.choix()['code'] ?? null) === null);

  protected readonly aEcrire = computed(() => {
    const r = this.rapport();
    return r ? r.creees + r.modifiees : 0;
  });

  protected readonly refusees = computed(() => this.rapport()?.refusees ?? []);

  protected readonly avertissements = computed(() => this.rapport()?.avertissements ?? []);

  /** Rien a ecrire : proposer « Importer » serait proposer un geste sans effet. */
  protected readonly rienAEcrire = computed(() => this.rapport() !== null && this.aEcrire() === 0);

  protected colonne(index: number | null | undefined): ColonneLue | undefined {
    return this.apercu()?.colonnes.find((c) => c.index === index);
  }

  protected choisirColonne(champ: string, colonne: number): void {
    if (this.correspondanceFigee()) {
      return;
    }
    this.choix.update((c) => ({ ...c, [champ]: colonne === this.aucune ? null : colonne }));
    this.regles.add(champ);
    // Le rapport affiche disait ce qu'entrerait l'ancienne correspondance : il ne vaut plus. (Les
    // listes etant bloquees pendant une verification, aucune n'est en cours ici.)
    this.rapport.set(null);
  }

  protected unite(n: number): string {
    return this.cible.unite[n > 1 ? 1 : 0];
  }

  // --- le modele ----------------------------------------------------------------------------

  protected telechargerLeModele(): void {
    this.http.get(`${API}/${this.cible.chemin}/modele`, { responseType: 'blob' }).subscribe({
      next: (classeur) => this.enregistrer(classeur, `modele-${this.cible.unite[1]}.xlsx`),
      error: (echec: unknown) =>
        this.erreur.set(messageDErreur(echec, "Le modèle n'a pas pu être téléchargé.")),
    });
  }

  private enregistrer(contenu: Blob, nom: string): void {
    const url = URL.createObjectURL(contenu);
    const lien = document.createElement('a');
    lien.href = url;
    lien.download = nom;
    lien.click();
    // Sans cette liberation, le classeur reste en memoire jusqu'au rechargement de la page.
    URL.revokeObjectURL(url);
  }

  // --- le fichier ---------------------------------------------------------------------------

  protected choisir(evenement: Event): void {
    const champ = evenement.target as HTMLInputElement;
    const choisi = champ.files?.[0] ?? null;
    // Le champ garde son fichier : sans cette remise a zero, rechoisir le meme fichier apres
    // l'avoir corrige ne declenche aucun evenement, et rien ne se passe.
    champ.value = '';
    this.deposer(choisi);
  }

  protected surSurvol(evenement: DragEvent): void {
    // Toujours empecher le comportement par defaut : sinon le navigateur ouvrirait le fichier
    // lache, et quitterait la page en plein import.
    evenement.preventDefault();
    if (this.envoi()) {
      // Le curseur « interdit », et le depot n'a pas lieu : le refus se voit avant de lacher.
      if (evenement.dataTransfer) {
        evenement.dataTransfer.dropEffect = 'none';
      }
      return;
    }
    this.survole.set(true);
  }

  protected surSortie(): void {
    this.survole.set(false);
  }

  protected surDepot(evenement: DragEvent): void {
    evenement.preventDefault();
    this.survole.set(false);
    this.deposer(evenement.dataTransfer?.files?.[0] ?? null);
  }

  /** Un fichier choisi est aussitot analyse : demander un second clic pour « voir » n'apporte rien. */
  private deposer(choisi: File | null): void {
    if (!choisi) {
      return;
    }
    // Pendant un import, le fichier en cours reste celui de l'ecran : son resultat doit s'afficher
    // sur lui, et non sur un fichier depose entre-temps. Le dire, plutot qu'ignorer en silence.
    if (this.envoi()) {
      this.snack.open('Import en cours : attendez qu’il se termine pour déposer un autre fichier.', 'Fermer', {
        duration: 5000,
      });
      return;
    }
    this.regles.clear();
    this.demande++;
    this.fichier.set(choisi);
    this.rapport.set(null);
    this.apercu.set(null);
    this.choix.set({});
    this.erreur.set(null);
    if (this.cible.correspondance) {
      this.lire(choisi);
    } else {
      this.simuler(choisi);
    }
  }

  /**
   * Lire les colonnes avant tout : un fichier au format du modele part droit a la simulation,
   * comme avant ; un autre fait d'abord dire quelle colonne porte quoi.
   */
  private lire(choisi: File, feuille?: number, ligneEntete?: number, garderLesChoix = false): void {
    const numero = ++this.demande;
    this.analyse.set(true);
    this.erreur.set(null);
    const corps = new FormData();
    corps.append('fichier', choisi);
    const params: Record<string, number> = {};
    if (feuille !== undefined) params['feuille'] = feuille;
    if (ligneEntete !== undefined) params['ligneEntete'] = ligneEntete;

    this.http
      .post<ApercuClasseur>(`${API}/${this.cible.chemin}/apercu`, corps, {
        params,
        context: new HttpContext().set(DELAI, 180_000),
      })
      .subscribe({
        next: (apercu) => {
          if (numero !== this.demande) {
            return;
          }
          this.analyse.set(false);
          this.apercu.set(apercu);
          this.feuilleAffichee.set(apercu.feuille);
          this.ligneAffichee.set(apercu.ligneEntete);
          if (apercu.conforme && feuille === undefined && ligneEntete === undefined) {
            this.simuler(choisi);
            return;
          }
          // Deplacer la ligne d'en-tete ne change pas ce que contiennent les colonnes : les champs
          // regles a la main restent — le prix en N, que rien ne pouvait deviner, ou une
          // categorie ecartee —, et seuls les autres prennent la proposition. Changer de feuille,
          // en revanche, repart de la proposition.
          const anciens = this.choix();
          // Une ligne choisie par megarde, vide ou sous les donnees, n'a aucune colonne : les
          // choix restent tels quels, et reviennent intacts avec la bonne ligne.
          if (garderLesChoix && apercu.colonnes.length === 0) {
            return;
          }
          if (!garderLesChoix) {
            this.regles.clear();
          }
          const presentes = new Set(apercu.colonnes.map((c) => c.index));
          const choix: Choix = {};
          // D'abord les champs regles a la main, tels quels — un « Aucune » reste « Aucune » —,
          // sauf une colonne qui n'existe plus sous la nouvelle ligne.
          for (const champ of CHAMPS) {
            if (this.regles.has(champ.cle)) {
              const ancien = anciens[champ.cle] ?? null;
              choix[champ.cle] = ancien !== null && presentes.has(ancien) ? ancien : null;
            }
          }
          // Puis la proposition pour les autres, sans reprendre une colonne deja donnee a la main.
          const prises = new Set(Object.values(choix).filter((c): c is number => c !== null));
          for (const champ of CHAMPS) {
            if (!this.regles.has(champ.cle)) {
              const propose = apercu.proposition[champ.cle] ?? null;
              choix[champ.cle] = propose !== null && !prises.has(propose) ? propose : null;
            }
          }
          this.choix.set(choix);
        },
        error: (echec: unknown) => {
          if (numero !== this.demande) {
            return;
          }
          this.analyse.set(false);
          // Les listes reviennent a l'apercu en vigueur : c'est lui que l'import enverra.
          const enVigueur = this.apercu();
          this.feuilleAffichee.set(enVigueur?.feuille ?? 0);
          this.ligneAffichee.set(enVigueur?.ligneEntete ?? 0);
          this.erreur.set(messageDErreur(echec, "Ce fichier n'a pas pu être lu."));
        },
      });
  }

  /** Une autre feuille, ou une autre ligne d'en-tete : les colonnes sont relues. */
  protected changerDeFeuille(feuille: number): void {
    const choisi = this.fichier();
    if (choisi && !this.correspondanceFigee()) {
      this.feuilleAffichee.set(feuille);
      this.rapport.set(null);
      this.lire(choisi, feuille);
    }
  }

  protected changerDEnTete(ligne: number): void {
    const choisi = this.fichier();
    if (choisi && !this.correspondanceFigee()) {
      this.ligneAffichee.set(ligne);
      this.rapport.set(null);
      this.lire(choisi, this.apercu()?.feuille ?? 0, ligne, true);
    }
  }

  /** La simulation avec les colonnes choisies : c'est elle qui dit ce qui entrera. */
  protected analyserAvecCesColonnes(): void {
    const choisi = this.fichier();
    if (choisi && this.correspondancePrete()) {
      this.erreur.set(null);
      this.simuler(choisi);
    }
  }

  private simuler(choisi: File): void {
    const numero = ++this.demande;
    this.analyse.set(true);
    // Le rapport affiche ne vaut plus des qu'une nouvelle verification part : le laisser, ce
    // serait laisser « Importer » sous les doigts pendant qu'on verifie autre chose.
    this.rapport.set(null);
    this.envoyer(choisi, true).subscribe({
      next: (rapport) => {
        if (numero !== this.demande) {
          return;
        }
        this.analyse.set(false);
        this.rapport.set(rapport);
      },
      error: (echec: unknown) => {
        if (numero !== this.demande) {
          return;
        }
        this.analyse.set(false);
        // Le message du serveur dit quelles colonnes il attendait, ou pourquoi le fichier est
        // illisible. Le remplacer par un texte generique effacerait la seule chose utile.
        this.erreur.set(messageDErreur(echec, "Ce fichier n'a pas pu être lu."));
      },
    });
  }

  protected recommencer(): void {
    this.regles.clear();
    this.demande++;
    this.analyse.set(false);
    this.fichier.set(null);
    this.rapport.set(null);
    this.apercu.set(null);
    this.choix.set({});
    this.erreur.set(null);
  }

  // --- l'ecriture ---------------------------------------------------------------------------

  protected importer(): void {
    const choisi = this.fichier();
    const verifie = this.rapport();
    // Importer suppose un rapport de simulation a l'ecran, et rien en cours : c'est ce rapport
    // que le gerant a lu, et c'est lui que l'import doit confirmer.
    if (!choisi || !verifie?.simulation || this.envoi() || this.analyse() || this.rienAEcrire()) {
      return;
    }
    const numero = ++this.demande;
    this.envoi.set(true);
    this.erreur.set(null);

    this.envoyer(choisi, false).subscribe({
      next: (rapport) => {
        this.envoi.set(false);
        if (numero !== this.demande) {
          return;
        }
        this.rapport.set(rapport);
        this.snack.open(`${rapport.creees} créé(s), ${rapport.modifiees} mis à jour.`, 'Fermer', {
          duration: 6000,
        });
      },
      error: (echec: unknown) => {
        this.envoi.set(false);
        if (numero !== this.demande) {
          return;
        }
        this.erreur.set(messageDErreur(echec, "L'import n'a pas pu être effectué."));
      },
    });
  }

  /** La correspondance a joindre a l'import ; aucune pour un fichier au format du modele. */
  private correspondance(): { feuille: number; ligneEntete: number; colonnes: Record<string, number> } | null {
    const apercu = this.apercu();
    if (!apercu || apercu.conforme) {
      return null;
    }
    const colonnes: Record<string, number> = {};
    for (const [champ, colonne] of Object.entries(this.choix())) {
      if (colonne !== null && colonne !== undefined) {
        colonnes[champ] = colonne;
      }
    }
    return { feuille: apercu.feuille, ligneEntete: apercu.ligneEntete, colonnes };
  }

  private envoyer(fichier: File, simulation: boolean): Observable<RapportImport> {
    const corps = new FormData();
    corps.append('fichier', fichier);
    const correspondance = this.correspondance();
    if (correspondance) {
      corps.append('correspondance', JSON.stringify(correspondance));
    }
    return this.http.post<RapportImport>(`${API}/${this.cible.chemin}`, corps, {
      params: { simulation },
      // Dix mille lignes se lisent et s'ecrivent en bien plus de vingt secondes : cet appel pose
      // son propre delai plutot que de faire remonter celui de toute l'application.
      context: new HttpContext().set(DELAI, 180_000),
    });
  }
}
