import { inject } from '@angular/core';
import { Routes } from '@angular/router';
import { gardeConnecte, gardeDeconnecte, gardeRoles } from './noyau/gardes';
import { accueilPour } from './noyau/roles';
import { Session } from './noyau/session';

export const routes: Routes = [
  {
    path: 'connexion',
    canActivate: [gardeDeconnecte],
    loadComponent: () => import('./connexion/connexion').then((m) => m.Connexion),
  },
  {
    // L'inscription libre d'un commerce, depuis le lien de l'application : sans compte, hors de
    // la coque. Un compte deja connecte n'a rien a y faire.
    path: 'inscription',
    canActivate: [gardeDeconnecte],
    loadComponent: () => import('./inscription/inscription').then((m) => m.Inscription),
  },
  {
    // Hors de la coque : on n'a rien d'autre a faire ici que choisir un mot de passe, et un menu
    // ne ferait que proposer des ecrans ou l'on n'ira pas.
    path: 'premier-mot-de-passe',
    canActivate: [gardeConnecte],
    loadComponent: () =>
      import('./connexion/premier-mot-de-passe').then((m) => m.PremierMotDePasse),
  },
  {
    // Le ticket d'un client, ouvert par le QR : sans compte, hors de la coque. Aucune garde — le
    // client qui scanne n'est pas connecte, et ne doit pas etre renvoye vers une page de connexion.
    path: 't/:code',
    loadComponent: () => import('./ticket/ticket-public').then((m) => m.TicketPublicPage),
  },
  {
    path: '',
    canActivate: [gardeConnecte],
    loadComponent: () => import('./coque/coque').then((m) => m.Coque),
    children: [
      {
        path: 'accueil',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_COMPTABLE', 'ROLE_SUPER_ADMIN')],
        loadComponent: () => import('./accueil/tableau-de-bord').then((m) => m.TableauDeBord),
      },
      {
        path: 'notifications',
        loadComponent: () =>
          import('./notifications/liste-notifications').then((m) => m.ListeNotifications),
      },
      {
        path: 'comptoir',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_CAISSIER')],
        loadComponent: () =>
          import('./comptoir/vente-au-comptoir').then((m) => m.VenteAuComptoir),
      },
      {
        path: 'stock',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_MAGASINIER', 'ROLE_COMPTABLE')],
        loadComponent: () => import('./stock/etat-du-stock').then((m) => m.EtatDuStock),
      },
      {
        // Les commandes des clients : les prendre, les valider (la marchandise est reservee), les
        // servir. Les memes roles que le serveur laisse ecrire.
        path: 'commandes',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_MAGASINIER')],
        loadComponent: () => import('./commandes/liste-commandes').then((m) => m.ListeCommandes),
      },
      {
        path: 'commandes/nouvelle',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_MAGASINIER')],
        loadComponent: () => import('./commandes/commande-client').then((m) => m.CommandeClient),
      },
      {
        path: 'commandes/:id',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_MAGASINIER')],
        loadComponent: () => import('./commandes/commande-client').then((m) => m.CommandeClient),
      },
      {
        // Ce qu'il faut recommander, calcule sur les ventes.
        path: 'reappro',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_MAGASINIER')],
        loadComponent: () => import('./achats/reappro').then((m) => m.Reappro),
      },
      {
        // Les rapports : ventes, marge, comparaisons.
        path: 'rapports',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_COMPTABLE')],
        loadComponent: () => import('./rapports/rapports').then((m) => m.Rapports),
      },
      {
        // Ou le commerce perd : demarque, impayes, stock qui dort.
        path: 'pertes',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_COMPTABLE')],
        loadComponent: () => import('./rapports/pertes').then((m) => m.Pertes),
      },
      {
        // La TVA par taux, les journaux, et le classeur du comptable.
        path: 'comptabilite',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_COMPTABLE')],
        loadComponent: () => import('./rapports/comptabilite').then((m) => m.Comptabilite),
      },
      {
        // Le document du mois, en A4 : a imprimer ou a enregistrer en PDF.
        path: 'rapport-du-mois',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_COMPTABLE')],
        loadComponent: () => import('./rapports/mois').then((m) => m.RapportDuMois),
      },
      {
        // Ce que rapporte chaque article : classes ABC, couverture, dormants.
        path: 'analyses',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_COMPTABLE')],
        loadComponent: () => import('./stock/analyses').then((m) => m.Analyses),
      },
      {
        // Les lots qui perissent : le magasinier les retire, le gerant rappelle.
        path: 'peremptions',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_MAGASINIER')],
        loadComponent: () => import('./stock/peremptions').then((m) => m.Peremptions),
      },
      {
        path: 'articles',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_MAGASINIER')],
        loadComponent: () => import('./catalogue/articles').then((m) => m.Articles),
      },
      {
        path: 'categories',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_MAGASINIER')],
        loadComponent: () => import('./catalogue/categories').then((m) => m.Categories),
      },
      {
        // Sans le magasinier, contrairement aux deux ecrans ci-dessus : un import reecrit les
        // prix de tout le magasin en un geste. Il tient la marchandise, pas la politique de prix.
        path: 'articles/import',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER')],
        data: { cible: 'articles' },
        loadComponent: () => import('./import/import-classeur').then((m) => m.ImportClasseur),
      },
      {
        // L'inventaire : compter le magasin et rattraper les ecarts. Le comptable en est
        // ecarte — il lit les valorisations, il ne compte pas les rayons.
        path: 'inventaire',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_MAGASINIER')],
        loadComponent: () => import('./inventaire/inventaire').then((m) => m.InventaireEcran),
      },
      // Les achats : passer une commande, puis recevoir ce qui arrive. Le chemin `/receptions`
      // ne couvrait que le second temps — on ne pouvait pas commander depuis l'application.
      {
        path: 'achats',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_MAGASINIER')],
        loadComponent: () => import('./achats/liste-achats').then((m) => m.ListeAchats),
      },
      {
        path: 'achats/nouvelle',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_MAGASINIER')],
        loadComponent: () =>
          import('./achats/commande-fournisseur').then((m) => m.CommandeFournisseur),
      },
      {
        path: 'achats/:id',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_MAGASINIER')],
        loadComponent: () =>
          import('./achats/commande-fournisseur').then((m) => m.CommandeFournisseur),
      },
      {
        path: 'achats/:id/reception',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_MAGASINIER')],
        loadComponent: () => import('./achats/reception').then((m) => m.Reception),
      },
      // Un signet sur l'ancien chemin continue de mener au bon endroit.
      { path: 'receptions', redirectTo: 'achats' },
      {
        path: 'clients/import',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER')],
        data: { cible: 'clients' },
        loadComponent: () => import('./import/import-classeur').then((m) => m.ImportClasseur),
      },
      {
        path: 'fournisseurs/import',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER')],
        data: { cible: 'fournisseurs' },
        loadComponent: () => import('./import/import-classeur').then((m) => m.ImportClasseur),
      },
      {
        path: 'clients',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_CAISSIER')],
        loadComponent: () => import('./repertoire/repertoire').then((m) => m.RepertoireEcran),
      },
      {
        path: 'fournisseurs',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_MAGASINIER')],
        loadComponent: () => import('./repertoire/repertoire').then((m) => m.RepertoireEcran),
      },
      {
        path: 'factures',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_COMPTABLE')],
        loadComponent: () => import('./factures/liste-factures').then((m) => m.ListeFactures),
      },
      {
        // La recette du magasin : plus pour le caissier, qui y lisait ce que son tiroir devait
        // contenir avant de le compter. Le serveur la lui refuse aussi.
        path: 'caisse',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_COMPTABLE')],
        loadComponent: () => import('./caisse/etat-de-caisse').then((m) => m.EtatDeCaisse),
      },
      {
        // Son tiroir : l'ouvrir, y noter les sorties, le fermer. Ceux qui vendent au comptoir.
        path: 'ma-caisse',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_CAISSIER')],
        loadComponent: () => import('./caisse/ma-caisse').then((m) => m.MaCaisse),
      },
      {
        // Les tiroirs vus du bureau : les valider, lire le journal du jour.
        path: 'caisses',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_COMPTABLE')],
        loadComponent: () =>
          import('./caisse/controle-des-caisses').then((m) => m.ControleDesCaisses),
      },
      {
        // Avant `caisses/:id`, qui le prendrait pour un identifiant.
        path: 'caisses/journal',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_COMPTABLE')],
        loadComponent: () => import('./caisse/journal-de-caisse').then((m) => m.JournalDeCaisse),
      },
      {
        // Le rapport d'un tiroir. Le caissier y lit les siens, ouverts depuis une notification ;
        // le serveur ne lui rend que ceux-la.
        path: 'caisses/:id',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_COMPTABLE', 'ROLE_CAISSIER')],
        loadComponent: () => import('./caisse/rapport-de-caisse').then((m) => m.RapportDeCaisse),
      },
      {
        path: 'sites',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER')],
        loadComponent: () => import('./parametres/sites').then((m) => m.SitesEcran),
      },
      {
        path: 'transferts',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_MAGASINIER')],
        loadComponent: () => import('./transferts/transferts').then((m) => m.Transferts),
      },
      {
        path: 'comptes',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_SUPER_ADMIN')],
        loadComponent: () => import('./comptes/comptes').then((m) => m.Comptes),
      },
      {
        // La plateforme : les commerces heberges. L'editeur seul, et le serveur le redit.
        path: 'commerces',
        canActivate: [gardeRoles('ROLE_SUPER_ADMIN')],
        loadComponent: () => import('./plateforme/commerces').then((m) => m.Commerces),
      },
      {
        // L'identite du magasin : ce que le ticket de caisse imprime en en-tete. Reserve a
        // l'administrateur, seul que le serveur laisse ecrire sur son entreprise.
        path: 'parametres',
        canActivate: [gardeRoles('ROLE_ADMIN')],
        loadComponent: () =>
          import('./parametres/identite-du-magasin').then((m) => m.IdentiteDuMagasin),
      },
      {
        // L'abonnement du commerce : statut, echeance, tarifs, comment payer, paiements recus.
        path: 'abonnement',
        canActivate: [gardeRoles('ROLE_ADMIN')],
        loadComponent: () => import('./abonnement/mon-abonnement').then((m) => m.MonAbonnement),
      },
      {
        // Le compte Xen du commerce — ou, pour l'editeur, celui qui recoit les abonnements.
        path: 'compte-xen',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_SUPER_ADMIN')],
        loadComponent: () => import('./xen/compte-xen').then((m) => m.CompteXenEcran),
      },
      {
        // Les ressources humaines et la paie : une option que l'editeur ouvre commerce par commerce.
        // Fermee, le menu n'en montre rien et le serveur refuse.
        path: 'personnel',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_COMPTABLE')],
        loadComponent: () => import('./personnel/employes').then((m) => m.Employes),
      },
      {
        path: 'personnel/nouveau',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER')],
        loadComponent: () => import('./personnel/employe').then((m) => m.EmployeEcran),
      },
      {
        // Avant `:id`, qui prendrait « equipe » pour un numero de dossier.
        path: 'personnel/equipe',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER')],
        loadComponent: () => import('./personnel/equipe').then((m) => m.EquipeSansDossier),
      },
      {
        path: 'personnel/:id',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_COMPTABLE')],
        loadComponent: () => import('./personnel/employe').then((m) => m.EmployeEcran),
      },
      {
        path: 'conges',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_COMPTABLE')],
        loadComponent: () => import('./personnel/conges').then((m) => m.CongesEcran),
      },
      {
        path: 'paie',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_COMPTABLE')],
        loadComponent: () => import('./paie/paies').then((m) => m.Paies),
      },
      {
        // Avant `paie/:id`, qui le prendrait pour un identifiant.
        path: 'paie/reglages',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_COMPTABLE')],
        loadComponent: () => import('./paie/reglages-paie').then((m) => m.ReglagesPaieEcran),
      },
      {
        path: 'paie/bulletins/:id',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_COMPTABLE')],
        loadComponent: () => import('./paie/bulletin').then((m) => m.BulletinEcran),
      },
      {
        path: 'paie/:id',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_COMPTABLE')],
        loadComponent: () => import('./paie/periode').then((m) => m.PeriodePaie),
      },
      // L'argent du commerce, compte par compte, et ce qu'il doit a ses fournisseurs.
      {
        path: 'factures-fournisseurs',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_COMPTABLE')],
        loadComponent: () => import('./tresorerie/factures-fournisseurs').then((m) => m.FacturesFournisseurs),
      },
      {
        path: 'tresorerie',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_COMPTABLE')],
        loadComponent: () => import('./tresorerie/comptes-soldes').then((m) => m.ComptesSoldes),
      },
      {
        path: 'tresorerie/:id',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_COMPTABLE')],
        loadComponent: () => import('./tresorerie/releve-compte').then((m) => m.ReleveCompte),
      },
      // Les impots et le bilan : l'autre option, ouverte de la meme facon.
      {
        path: 'bilan',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_COMPTABLE')],
        loadComponent: () => import('./fiscal/bilan').then((m) => m.BilanEcran),
      },
      {
        path: 'depenses',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_COMPTABLE')],
        loadComponent: () => import('./fiscal/depenses').then((m) => m.DepensesEcran),
      },
      {
        path: 'declarations',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_COMPTABLE')],
        loadComponent: () => import('./fiscal/declarations').then((m) => m.DeclarationsEcran),
      },
      {
        path: 'declarations/reglages',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_COMPTABLE')],
        loadComponent: () => import('./fiscal/reglages-fiscaux').then((m) => m.ReglagesFiscauxEcran),
      },
      {
        path: 'bareme-paie',
        canActivate: [gardeRoles('ROLE_SUPER_ADMIN')],
        loadComponent: () => import('./plateforme/bareme-paie').then((m) => m.BaremePaieEcran),
      },
      {
        // L'assistant de demarrage : les premiers pas d'un commerce qu'on vient d'inscrire. Le
        // gerant seul, comme la route qui le sert.
        path: 'demarrage',
        canActivate: [gardeRoles('ROLE_ADMIN')],
        loadComponent: () => import('./demarrage/assistant').then((m) => m.AssistantDemarrage),
      },
      {
        // La vitrine du design system : les composants communs dans tous leurs etats. Hors du
        // menu ; on y vient en tapant l'adresse, pour juger un composant ou un changement de jeton.
        path: 'design',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_SUPER_ADMIN')],
        loadComponent: () => import('./design/vitrine').then((m) => m.Vitrine),
      },
      {
        // Les campagnes de promotion : le gerant met des articles en promotion sur une periode.
        path: 'campagnes',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER')],
        loadComponent: () => import('./campagnes/campagnes').then((m) => m.CampagnesEcran),
      },
      {
        // Le programme de fidelite : une decision commerciale, celle du gerant.
        path: 'fidelite',
        canActivate: [gardeRoles('ROLE_ADMIN', 'ROLE_MANAGER')],
        loadComponent: () =>
          import('./parametres/programme-fidelite').then((m) => m.ProgrammeFidelite),
      },
      // La racine mene a l'accueil du role, et non a une page fixe.
      //
      // Elle sert a ceux qui arrivent par un signet ou en tapant l'adresse : un administrateur
      // tombait alors sur ses notifications plutot que sur son tableau de bord, et un caissier
      // sur un ecran qui ne le concerne pas. La redirection se resout au moment ou l'on passe,
      // avec les roles qu'on a ce jour-la.
      {
        path: '',
        pathMatch: 'full',
        redirectTo: () => accueilPour(inject(Session).roles()),
      },
    ],
  },
  { path: '**', redirectTo: '' },
];
