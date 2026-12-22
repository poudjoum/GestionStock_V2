import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { MatBadgeModule } from '@angular/material/badge';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { filter } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe, DecimalPipe, NgTemplateOutlet } from '@angular/common';
import { Session } from '../noyau/session';
import { Sites } from '../noyau/sites';
import { Reseau } from '../noyau/reseau';
import { FileDesVentes } from '../comptoir/file-des-ventes';
import { Notifications } from '../notifications/notifications.service';
import { NotificationsPush } from '../notifications/push.service';
import { GROUPES, LIBELLE_DES_ROLES, MENU, accueilPour, groupesPour, menuPour } from '../noyau/roles';
import { Logo } from '../design/logo';
import { Abonnements } from '../abonnement/abonnement.service';
import { Personnel } from '../personnel/personnel.service';
import { Fiscal } from '../fiscal/fiscal.service';

/**
 * La coque : ce qui entoure chaque ecran.
 *
 * Le menu vient du role, et non d'une liste figee. Six roles font six metiers differents, et
 * montrer a un caissier les ecrans du comptable ne sert qu'a l'egarer.
 *
 * Deux dispositions, pas une mise en page qui retrecit. Sur telephone, les gestes de tous les
 * jours vont dans une barre en bas, sous le pouce ; sur un ecran large, tout le menu tient dans
 * une colonne a gauche avec le compte en pied.
 *
 * Seul le contenu defile. La barre du haut et celle du bas restent en place : sur un long
 * inventaire, perdre le titre et la navigation en faisant defiler oblige a remonter pour savoir
 * ou l'on est.
 */
@Component({
  selector: 'app-coque',
  imports: [
    DatePipe,
    DecimalPipe,
    NgTemplateOutlet,
    RouterOutlet,
    RouterLink,
    RouterLinkActive,
    MatBadgeModule,
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    Logo,
  ],
  templateUrl: './coque.html',
  styleUrl: './coque.css',
})
export class Coque implements OnInit {
  private readonly session = inject(Session);
  private readonly sitesService = inject(Sites);
  protected readonly sites = this.sitesService.sites;
  protected readonly siteActif = this.sitesService.actif;
  protected readonly plusieursSites = this.sitesService.plusieurs;
  private readonly notifications = inject(Notifications);
  private readonly router = inject(Router);
  private readonly reseau = inject(Reseau);
  private readonly file = inject(FileDesVentes);
  private readonly push = inject(NotificationsPush);
  private readonly abonnements = inject(Abonnements);
  private readonly personnel = inject(Personnel);
  private readonly fiscal = inject(Fiscal);

  /**
   * Le bandeau de l'abonnement, quand il y a quelque chose a faire : un commerce qui attend son
   * activation, une echeance a moins d'un mois, un retard. Tout le personnel le voit — le caissier
   * sera le premier a buter sur une porte fermee — ; seul le gerant a le lien vers la page.
   */
  protected readonly bandeau = computed(() => {
    const a = this.abonnements.courant();
    if (!a) {
      return null;
    }
    const jours = a.joursRestants;
    const date = (iso: string | null) =>
      iso ? new Date(iso + 'T00:00:00').toLocaleDateString('fr-FR', { day: 'numeric', month: 'long' }) : '';
    switch (a.statut) {
      case 'EN_ATTENTE':
        return {
          ton: 'info',
          texte:
            'Votre commerce attend son activation : configurez-le dès maintenant. La vente s’ouvrira dès l’activation.',
        };
      case 'EN_RETARD':
        return {
          ton: 'danger',
          texte: `Abonnement échu : l’accès sera fermé le ${date(a.finDeGrace)} si le paiement n’est pas reçu.`,
        };
      case 'ESSAI':
      case 'ACTIF':
        if (jours != null && jours <= 30) {
          const quand = jours <= 0 ? 'aujourd’hui' : jours === 1 ? 'demain' : `dans ${jours} jours`;
          return {
            ton: 'alerte',
            texte:
              a.statut === 'ESSAI'
                ? `Votre année offerte se termine ${quand} (${date(a.echeance)}).`
                : `Votre abonnement arrive à échéance ${quand} (${date(a.echeance)}).`,
          };
        }
        return null;
      default:
        return null;
    }
  });
  protected readonly estGerant = computed(() => this.session.roles().includes('ROLE_ADMIN'));

  protected readonly username = this.session.username;
  protected readonly nonLues = this.notifications.nonLues;

  /**
   * L'etat du reseau et des ventes faites hors ligne, visibles de partout.
   *
   * Pas seulement au comptoir : le gerant qui consulte l'etat de caisse doit savoir que des ventes
   * de l'appareil ne sont pas encore arrivees — sans quoi le total qu'il lit est faux, et il ne
   * le sait pas.
   */
  protected readonly joignable = this.reseau.joignable;
  protected readonly aEnvoyer = computed(() => this.file.aEnvoyer().length);
  protected readonly refusees = this.file.refusees;
  protected readonly envoiEnCours = this.file.enCours;
  protected readonly entrees = computed(() => menuPour(this.session.roles(), this.personnel.actif(), this.fiscal.actif()));
  protected readonly principales = computed(() => this.entrees().filter((e) => e.principal));
  protected readonly groupes = computed(() => groupesPour(this.session.roles(), this.personnel.actif(), this.fiscal.actif()));
  /** La page d'arrivee du role : le logo y ramene. */
  protected readonly accueil = computed(() => accueilPour(this.session.roles()));
  /** Le menu complet du telephone, ouvert par le bouton « Menu » de la barre du bas. */
  protected readonly feuilleOuverte = signal(false);
  protected readonly metier = computed(() => {
    const roles = this.session.roles().filter((role) => role !== 'ROLE_USER');
    return roles.map((role) => LIBELLE_DES_ROLES[role]).join(', ') || 'Utilisateur';
  });

  /** Deux lettres dans une pastille : une photo de profil serait un champ de plus a remplir. */
  protected readonly initiales = computed(() =>
    (this.session.username() ?? '?').slice(0, 2).toUpperCase(),
  );

  /**
   * Les groupes deplies du menu. Celui de la page ouverte se deplie de lui-meme ; les autres
   * restent comme on les a laisses, sur cet appareil.
   */
  private readonly ouverts = signal<Set<string>>(groupesMemorises());
  /** L'identifiant du groupe de la page courante, pour le deplier et le signaler replie. */
  protected readonly groupeActif = signal<string | null>(null);

  protected estOuvert(groupe: string): boolean {
    return this.ouverts().has(groupe);
  }

  protected basculer(groupe: string): void {
    const suivants = new Set(this.ouverts());
    if (!suivants.delete(groupe)) {
      suivants.add(groupe);
    }
    this.ouverts.set(suivants);
    memoriser(suivants);
  }

  /** On arrive dans un groupe : il se deplie, sans replier les autres. */
  private deplierLeGroupeDe(url: string): void {
    const groupe = idDuGroupePour(url);
    this.groupeActif.set(groupe);
    if (groupe && !this.ouverts().has(groupe)) {
      const suivants = new Set(this.ouverts()).add(groupe);
      this.ouverts.set(suivants);
      memoriser(suivants);
    }
  }

  /** Le groupe de la page courante, au-dessus du titre : « Ventes », « Stock »… */
  protected readonly groupeCourant = signal<string | null>(null);

  /** Le titre de la page courante, lu dans le menu plutot que redeclare par chaque ecran. */
  protected readonly titre = signal('GestionStock');

  constructor() {
    this.router.events
      .pipe(
        filter((e): e is NavigationEnd => e instanceof NavigationEnd),
        takeUntilDestroyed(),
      )
      .subscribe((e) => {
        this.titre.set(titrePour(e.urlAfterRedirects));
        this.groupeCourant.set(groupePour(e.urlAfterRedirects));
        this.deplierLeGroupeDe(e.urlAfterRedirects);
        // Une page choisie dans le menu complet du telephone le referme.
        this.feuilleOuverte.set(false);
      });
    this.titre.set(titrePour(this.router.url));
    this.groupeCourant.set(groupePour(this.router.url));
    this.deplierLeGroupeDe(this.router.url);
  }

  /**
   * Change de site et recharge l'ecran : tout ce qu'il montre — le stock, la caisse, l'inventaire —
   * etait celui de l'autre site.
   */
  protected changerDeSite(idSite: number): void {
    if (idSite === this.siteActif()?.id) {
      return;
    }
    this.sitesService.choisir(idSite);
    const ici = this.router.url;
    void this.router.navigateByUrl('/', { skipLocationChange: true }).then(() => this.router.navigateByUrl(ici));
  }

  ngOnInit(): void {
    // Qui suis-je, redemande au serveur : le stockage local sert a dessiner le menu tout de
    // suite, la reponse du serveur le corrige. Un role retire pendant la nuit disparait donc au
    // premier chargement du matin.
    this.session.chargerLeCompte().subscribe({
      next: (compte) => {
        // Le mot de passe est encore celui que l'editeur a envoye par courriel : deux personnes
        // le connaissent, et une boite aux lettres le conserve. On ne va nulle part avant d'en
        // avoir choisi un autre.
        //
        // La redirection est ici, et non dans une garde de route : le compte n'est connu qu'apres
        // cet appel, et une garde qui s'executerait avant lui laisserait passer la premiere
        // navigation — celle qui suit la connexion, justement.
        if (compte.motdepasseAChanger) {
          this.router.navigateByUrl('/premier-mot-de-passe');
        }
      },
      error: () => undefined,
    });
    // Les sites du compte : de quoi dessiner le selecteur, et poser le site actif sur les
    // requetes. Sans reponse, on travaille au site par defaut du compte, que le serveur choisit.
    this.sitesService.charger().subscribe({ error: () => undefined });
    this.notifications.rafraichirLeCompte();
    // L'abonnement du commerce, pour le bandeau. L'editeur n'a pas de commerce a lui.
    if (!this.session.roles().includes('ROLE_SUPER_ADMIN')) {
      this.abonnements.charger().subscribe({ error: () => undefined });
      // Les options ouvertes par l'editeur ajoutent leur groupe au menu.
      this.personnel.chargerEtat();
      this.fiscal.chargerEtat();
    }
    // L'abonnement de l'appareil redonne au compte qui vient de se connecter.
    void this.push.demarrer();
  }

  protected envoyerMaintenant(): void {
    void this.file.envoyer();
  }

  protected reessayer(referenceClient: string): void {
    void this.file.reessayer(referenceClient);
  }

  /**
   * L'appareil est retire du compte avant la deconnexion, tant que le jeton vaut encore : sur une
   * caisse partagee, celui qui part ne doit plus y recevoir ses alertes de stock.
   */
  protected async seDeconnecter(): Promise<void> {
    await this.push.oublierCetAppareil();
    this.session.seDeconnecter();
    location.assign('/connexion');
  }
}

function titrePour(url: string): string {
  const chemin = '/' + (url.split('?')[0].split('/')[1] ?? '');
  const entree = MENU.find((e) => e.chemin === chemin);
  if (entree) {
    return entree.libelle;
  }
  if (chemin === '/notifications') return 'Notifications';
  // Les categories n'ont pas d'entree de menu : on y arrive depuis le catalogue.
  if (chemin === '/categories') return 'Catégories';
  if (chemin === '/accueil' || chemin === '/') return 'Accueil';
  // La vitrine du design system, hors menu.
  if (chemin === '/design') return 'Design system';
  return 'GestionStock';
}

const CLE_DES_GROUPES = 'gs.menu.groupes-ouverts';

/**
 * Les groupes deplies, gardes sur l'appareil : un confort, pas une donnee. Le stockage peut etre
 * vide ou refuse — navigation privee, donnees effacees — ; on repart alors de tout replie, et le
 * groupe de la page ouverte se deplie de lui-meme.
 */
function groupesMemorises(): Set<string> {
  try {
    const lu = JSON.parse(localStorage.getItem(CLE_DES_GROUPES) ?? '[]');
    return new Set(Array.isArray(lu) ? lu.filter((g): g is string => typeof g === 'string') : []);
  } catch {
    return new Set();
  }
}

function memoriser(groupes: Set<string>): void {
  try {
    localStorage.setItem(CLE_DES_GROUPES, JSON.stringify([...groupes]));
  } catch {
    // Sans stockage, le menu marche quand meme : il oubliera simplement au prochain chargement.
  }
}

function idDuGroupePour(url: string): string | null {
  const chemin = '/' + (url.split('?')[0].split('/')[1] ?? '');
  return MENU.find((e) => e.chemin === chemin)?.groupe ?? null;
}

/** Le nom du groupe de la page, pour la ligne au-dessus du titre. Rien pour l'accueil. */
function groupePour(url: string): string | null {
  const chemin = '/' + (url.split('?')[0].split('/')[1] ?? '');
  const entree = MENU.find((e) => e.chemin === chemin);
  const groupe = GROUPES.find((g) => g.id === entree?.groupe)?.libelle ?? null;
  // « Stock › Stock » ne dirait rien : le groupe ne se repete pas quand il porte le nom de la page.
  return groupe && groupe !== entree?.libelle ? groupe : null;
}
