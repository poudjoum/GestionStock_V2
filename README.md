# GestionDeStock

API REST de gestion de stock (Spring Boot 3.5, Java 17, PostgreSQL) : articles, categories, clients,
fournisseurs, commandes client et fournisseur, ventes, utilisateurs et roles, avec authentification
par jeton JWT et documentation Swagger.

## Demarrage

Il faut un JDK 17 et Docker. Maven n'est pas necessaire : le depot porte son wrapper (`mvnw`).

```bash
cp .env.example .env     # puis renseignez DB_PASSWORD et JWT_SECRET
docker compose up -d     # PostgreSQL sur 5432, Adminer sur http://localhost:8081
./mvnw spring-boot:run
```

Sous PowerShell, les variables de `.env` ne sont pas chargees toutes seules :

```powershell
Get-Content .env | Where-Object { $_ -match '^\s*[A-Za-z_]+=' } |
  ForEach-Object { $k,$v = $_ -split '=',2; Set-Item -Path "env:$($k.Trim())" -Value $v.Trim() }
.\mvnw.cmd spring-boot:run
```

L'API ecoute sur `http://localhost:9092`, et les chemins metier sont prefixes par
`/gestiondestock/v1`. Swagger UI (`http://localhost:9092/swagger-ui/index.html`) est **ferme par
defaut** — en production, il donnait a n'importe qui la carte de toutes les routes. Pour l'ouvrir
sur son poste : `SWAGGER_ACTIF=true` dans `.env` ou dans l'environnement.

Si un PostgreSQL tourne deja sur la machine, changez `DB_PORT` **et** le port de `DB_URL` dans
`.env` — les deux doivent s'accorder.

## Configuration

Aucun secret n'est ecrit dans le depot : `application.yml` ne contient que des references a des
variables d'environnement, decrites dans `.env.example`. `.env` n'est pas versionne.

`DB_PASSWORD` et `JWT_SECRET` n'ont pas de valeur de repli : sans elles, l'application refuse de
demarrer. C'est voulu — une application qui demarre sur un secret par defaut signe des jetons que
n'importe qui peut refabriquer.

> **Les secrets de l'ancienne configuration sont compromis.** Le mot de passe de la base, le secret
> JWT et les quatre cles Flickr ont ete versionnes en clair dans `src/main/resources/application.yml`
> et restent lisibles dans l'historique Git, y compris apres leur retrait. Ils sont a renouveler chez
> leur emetteur : nouvelles cles Flickr, nouveau mot de passe sur toute base ou l'ancien servait.

## Base de donnees

Le schema appartient aux migrations Flyway de `src/main/resources/db/migration/`, appliquees au
demarrage :

- `V1__init.sql` — les quatorze tables.
- `V2__roles_de_base.sql` — les six roles de `ERole`. Sans eux, `/api/auth/signup` echoue sur
  « Error: Role is not found » et aucun compte ne peut etre cree.
- `V3__unicite_des_comptes.sql` — identifiant et courriel uniques. La verification existait en
  Java avant insertion, mais entre le controle et l'ecriture une seconde requete passe : seule la
  base voit les deux insertions. Un doublon rend un **409**.
- `V4__etat_des_commandes.sql` — le cycle de vie des commandes. Les commandes fournisseur
  anterieures y naissent `LIVREE` et non `EN_PREPARATION` : elles ont ete saisies quand
  l'enregistrement faisait entrer la marchandise, leur stock est donc deja compte, et les livrer a
  nouveau le doublerait.
- `V5__annulation_de_vente_et_motif.sql` — l'annulation d'une vente, et le motif porte par chaque
  mouvement de stock. Le motif est nullable : les mouvements anterieurs n'en ont pas, et leur en
  inventer un serait pire que de reconnaitre qu'on l'ignore.
- `V6__facturation.sql` — factures, lignes de facture et la sequence des numeros.
- `V7__vente_liee_a_une_commande.sql` — le lien entre une vente et la commande qu'elle sert, et le
  client sur la facture. Le lien est nullable — une vente au comptoir n'a pas de commande derriere
  elle — mais unique : deux ventes sur la meme commande sortiraient deux fois la marchandise.
- `V8__client_sur_la_vente.sql` — le client rattache a la vente elle-meme. Les ventes deja issues
  d'une commande y recopient le sien, pour que la lecture n'ait qu'un seul chemin a suivre.
- `V9__tva_de_l_entreprise.sql` — le regime de TVA sur l'entreprise, et la mention correspondante
  sur la facture. Les entreprises deja enregistrees recoivent 19,25 % et restent assujetties, ce
  qui reproduit ce que faisaient leurs articles.
- `V10__cloisonnement_par_entreprise.sql` — le role `ROLE_SUPER_ADMIN`, les index sur la colonne de
  cloisonnement, et `mvt_stk.id_entreprise` passe en `bigint` : c'etait la seule table a porter un
  entier la ou toutes les autres ont un `bigint`, et un cloisonnement qui compare des identifiants
  ne peut pas vivre avec deux types.
- `V11__comptes_actifs.sql` — l'etat ouvert ou ferme d'un compte. Les comptes existants restent
  ouverts.
- `V12__amorcage_super_admin.sql` — promeut le compte le plus ancien non rattache a une entreprise,
  s'il n'existe aucun super-administrateur. Sans lui, une installation deja en service n'aurait
  personne pour ouvrir une entreprise.
- `V13__reglement_des_factures.sql` — les encaissements. Un reglement est un mouvement, pas un
  solde : ce qui a ete paye se somme a la lecture.
- `V14__seuil_d_alerte.sql` — la quantite sous laquelle un article est signale. Nullable : tous
  n'ont pas a etre surveilles.
- `V15__livraison_partielle.sql` — la quantite livree par ligne et l'etat `PARTIELLEMENT_LIVREE`.
  Les lignes des commandes deja livrees y sont marquees livrees en entier, sans quoi elles
  paraitraient attendre encore toute leur marchandise — et l'on pourrait la recevoir une seconde
  fois.
- `V16__cloture_des_reliquats.sql` — l'etat `CLOTUREE` et le motif qui l'accompagne, pour solder
  une commande dont le reste n'arrivera jamais.
- `V17__jetons_de_rafraichissement.sql` — le jeton qui permet d'en obtenir un autre. Il porte le
  motif de sa revocation, parce que c'est lui qui decide de ce qui se passe si ce jeton revient.
- `V18__ventes_synchronisables.sql` — la reference que le poste de vente donne a une vente avant
  de l'envoyer, unique, pour qu'un envoi rejoue ne vende pas deux fois.
- `V19__notifications.sql` — ce qu'on lit dans l'application, et ce qui doit en sortir. Deux
  tables : une notification a un etat « lu », un envoi a des tentatives.

`spring.jpa.hibernate.ddl-auto` vaut `validate` : une entite modifiee sans migration correspondante
fait echouer le demarrage, au lieu de laisser la base diverger jusqu'a la premiere requete comme le
faisait `update`.

Pour repartir d'une base vide : `docker compose down -v && docker compose up -d`.

## Mouvements de stock

Le stock reel d'un article est la somme de ses entrees moins celle de ses sorties — jamais une
colonne « quantite en stock » tenue a jour a cote : une colonne se desynchronise au premier
traitement interrompu, une somme de mouvements non.

- Une **vente** sort la marchandise du magasin. Vente, lignes et mouvements sont ecrits dans une
  seule transaction : si une ligne manque de stock, la vente entiere est refusee. Vendre la moitie
  d'un panier sans le dire serait pire que refuser.
- Une **commande fournisseur** fait entrer la marchandise **a sa livraison**, pas a son
  enregistrement : le stock ne monte plus avant que le camion n'arrive.
- Une **commande client** ne bouge pas le stock par elle-meme : c'est un engagement. La sortie a
  lieu quand une vente la sert (`POST /commandes-clients/{id}/vente`).
- Le sens d'un mouvement vient de la route appelee (`/mouvements/entree`, `/mouvements/sortie`) et
  jamais du corps de la requete, sans quoi il suffirait de mentir sur le type pour creer du stock.
  Le **motif** obeit a la meme regle : il dit ce qui a reellement eu lieu (livraison, vente,
  annulation, correction, saisie manuelle) et non ce que l'appelant declare. Sans lui, deux
  entrees de 15 sur un article, l'une venue du fournisseur et l'autre d'une vente annulee, seraient
  indiscernables — et c'est justement ce qu'on cherche a comprendre quand un stock ne tombe pas
  juste.

## Les deux facons de vendre

**Au comptoir.** La vente se construit article par article : c'est le supermarche, ou l'on ne
connait le panier qu'une fois le dernier article passe.

```
POST  /gestiondestock/v1/ventes/create                    la vente et ses premieres lignes
POST  /gestiondestock/v1/ventes/{id}/lignes               un article de plus
PATCH /gestiondestock/v1/ventes/{id}/client/{idClient}    a qui l'on vend
```

Chaque ajout sort immediatement sa quantite du magasin, et echoue si le stock ne suit pas — sans
rien laisser derriere lui.

Le **client appartient a la vente** : il se donne a la creation, ou s'attribue apres coup tant que
la vente n'est ni annulee ni facturee — le caissier ne sait pas toujours d'avance a qui il vend,
le client se faisant souvent connaitre au moment de payer. Il reste facultatif : la vente de
comptoir anonyme est le cas ordinaire.

**Sur commande client.** La commande est un engagement : elle ne touche pas au stock. C'est la
vente qui la sert qui sort la marchandise.

```
POST /gestiondestock/v1/commandes-clients/{id}/vente
```

La commande doit etre `VALIDEE` — servir une commande encore en preparation reviendrait a sortir
une marchandise que personne n'a confirmee. La vente reprend ses lignes, le stock sort, et la
commande passe `LIVREE`, ce qui la fige : une commande ne se sert donc qu'une fois. Le tout dans
une seule transaction — servir a moitie une commande sans le dire serait pire que de refuser.

Le client de la commande devient celui de la vente : la lecture n'a ensuite qu'un seul chemin a
suivre, que la vente vienne du comptoir ou d'une commande. La facture porte le nom du client
lorsqu'il est connu, et reste anonyme sinon — c'est le ticket de caisse, pas une anomalie.

Servir emet la facture, dans la meme transaction : sans elle, la livraison n'apparaissait nulle
part parmi ce qu'il reste a encaisser. Une commande servie en deux fois a donc deux factures.

```
GET  /gestiondestock/v1/commandes-clients/{id}/factures   # les livraisons, leur facture, le reste du
POST /gestiondestock/v1/commandes-clients/{id}/factures   # facture les livraisons d'avant, une seule fois
```

### Vendre sans reseau

Une vente faite sur un poste hors ligne s'envoie a la reconnexion. Elle est **un fait a constater,
non une transaction a autoriser** : la marchandise est deja partie.

```
POST /gestiondestock/v1/ventes/synchronisation

{ "code": "V-1042",
  "referenceClient": "3f2a9c1e-5b7d-4e8a-9c21-7d4e5f6a8b90",
  "datevente": "2026-09-21T09:14:00Z",
  "ligneVente": [ { "article": { "id": 5 }, "quantite": 2, "prixUnitaire": 5000 } ] }
```

Trois differences avec une vente de comptoir, toutes tirees de cette seule phrase.

**Une identite venue du poste de vente.** `referenceClient` est un UUID que le poste tire
lui-meme. Rejouer la meme reference rend la vente deja enregistree au lieu d'en creer une
seconde : un telephone qui perd le reseau au milieu d'un envoi ne sait pas si l'envoi est passe,
il reessaie. L'identifiant de base ne pouvait pas servir a cela — il n'existe qu'une fois la vente
ecrite, donc trop tard. Deux envois simultanes de la meme reference sont rattrapes aussi : le
second retrouve le travail du premier, ce qui est exactement ce qu'il demandait.

La reference est facultative sur `/ventes/create` et y fait le meme office : le comptoir aussi
peut perdre sa reponse.

**Sa date reelle.** `datevente` fait foi ici, et nulle part ailleurs. Une vente de 9 h
synchronisee a midi doit peser sur la caisse de 9 h, et son mouvement de stock porte la meme date.
Une date dans le futur est refusee, avec cinq minutes de tolerance — l'horloge d'un telephone
derive, et refuser une vente pour deux minutes d'avance rendrait la synchronisation capricieuse.
Sur `/ventes/create`, la date envoyee est ignoree : antidater une vente de comptoir ferait entrer
une recette dans une caisse deja arretee.

**Le stock ne s'y oppose pas.** Deux caisses vendent hors ligne le dernier sac de ciment ; la
seconde synchronise et serait refusee, alors que le sac est parti. Refuser n'empecherait rien —
cela effacerait seulement la trace de ce qui a eu lieu. Le stock passe donc sous zero.

Ce n'est pas une erreur a masquer mais un **signal** : l'article remonte dans `/stock/alertes`
avec le statut `NEGATIF`, distinct de `RUPTURE`. Les deux n'appellent pas le meme geste — une
rupture se commande au fournisseur, un negatif se compte sur l'etagere.

Le reste continue de refuser une sortie au-dela du stock : `/ventes/create`, `/ventes/{id}/lignes`
et les deux routes de `/mouvements`. Laisser un appelant quelconque antidater une sortie ou passer
sous zero permettrait de fabriquer un stock qui n'a jamais existe.

**L'encaissement voyage avec la vente.** Hors ligne, le comptoir a pris l'argent sans pouvoir ni
facturer ni encaisser :

```json
{ "...": "...", "encaissement": { "montant": 20000, "mode": "ESPECES" } }
```

Le serveur enregistre alors la vente, emet sa facture et y porte le reglement, **dans une seule
transaction**. Envoye a part, une fois la connexion revenue, l'encaissement aurait eu deux defauts :

- **Il serait date du jour de l'envoi.** L'etat de caisse additionne les reglements par leur date :
  les especes de lundi, synchronisees mardi, compteraient dans le tiroir de mardi, et le comptage
  de lundi soir ne tomberait plus juste. Le reglement porte donc la date de la vente — le seul qui
  la porte, parce que c'est bien ce jour-la que l'argent est entre.
- **Rejoue, il serait encaisse deux fois.** Ici, un envoi rejoue retrouve la vente, reprend sa
  facture et n'y ajoute pas de second reglement.

Le montant est **plafonne** au total de la facture, et non refuse : le poste envoie ce que le client
a tendu, le surplus est la monnaie rendue. Un montant nul facture sans encaisser — la vente a
credit. Sans `encaissement`, rien ne change : la vente seule, sans facture. Une vente annulee
entre-temps ne se facture pas, et l'envoi reussit quand meme — sans quoi il resterait en file sur
le poste pour toujours.

La facture, elle, porte la date de la synchronisation : elle n'existait pas avant, et son numero
suit l'ordre d'emission.

## Le QR du ticket et la fidelite

Chaque ticket porte un QR. Le client le scanne avec son telephone, sans compte, et retrouve son
achat : le magasin, la date, **les articles**, le total — et les points que ce ticket lui vaut. Un
jeu viendra s'y brancher pour favoriser les ventes ; ces tickets-la seront deja imprimes, et
vaudront deja leurs points.

```
GET /gestiondestock/v1/tickets/{code}        sans compte : le ticket du client
```

**Le code.** Douze caracteres de l'alphabet de Crockford — sans I, L, O ni U —, soit soixante bits
tires au hasard : on ne devine pas le ticket d'un autre, et il se recopie a la main si le QR est
abime (`7K3M-9P2Q-A4TZ`, imprime sous le QR). La lecture tolere minuscules, tirets et les lettres
qu'une thermique rend ambigues (O pour 0, I ou L pour 1).

- **Tire au comptoir**, et non par le serveur : un ticket imprime hors ligne porte deja le sien, et
  le serveur le garde tel quel a la synchronisation. Une vente arrivee sans code — une commande
  servie, un appel d'API — en recoit un du serveur.
- **Distinct de `referenceClient`**, qui sert a rejouer un envoi sans vendre deux fois et n'a rien a
  faire sur un papier qui circule.
- Un code mal forme est **refuse, pas remplace** : remplace, il ne serait plus celui du papier.

**Ce que la page montre, et rien de plus.** Ni le nom du client, ni le caissier, ni le numero de
facture : quelqu'un qui ramasse le ticket d'un autre n'apprend que ce que le papier disait deja. Un
code inconnu et un code mal forme rendent la meme reponse. Les articles viennent de la facture, qui
les a figes a la vente : un article renomme depuis ne change pas le ticket du client. Un ticket
imprime hors ligne et pas encore arrive le dit, au lieu de passer pour un faux.

**L'adresse du QR** est `ADRESSE_PUBLIQUE` (renvoyee au front par `/entreprises/mienne`), et non
celle de la page : ouvert sur le reseau du magasin, le front ne connait que `http://192.168.1.100:9093`,
qui ne mene nulle part depuis le telephone d'un client. Sans adresse publique connue, le ticket
imprime le code sans QR plutot qu'un QR qui ne mene nulle part.

**Les points** : un par tranche entiere de `montantParPoint` payee TTC, sur un seul ticket — 25 000 F
donnent 2 points a 10 000 F le point, 9 000 F n'en donnent aucun. Chaque commerce regle son montant
et peut couper le programme, dans l'ecran de son magasin. Une vente annulee ne vaut rien, et la page
le dit. La regle est ecrite une fois de chaque cote (`PointsFidelite`, et le composant du ticket).

Le QR est dessine en SVG — net a toute taille sur une thermique — avec une correction de niveau Q, qui
tolere un quart de modules illisibles : un ticket passe dans une poche. Le codage est confie a
`qrcode-generator`, sans dependance ; chaque QR produit est relu dans les tests par un decodeur
independant (`jsqr`), et le QR affiche par le comptoir l'a ete lui aussi a l'essai.

## TVA

Le regime de TVA se parametre **sur l'entreprise**, a son enregistrement :

```json
{ "nom": "...", "assujettieTva": true, "tauxTva": 19.25 }
```

Il n'existait auparavant que sur l'article, ou il fallait le redire a chaque creation — et rien ne
permettait de dire qu'une entreprise n'est pas assujettie. Toutes collectaient la TVA, ce qui est
faux : certaines la reversent aux impots par declaration, d'autres n'y sont pas soumises.

L'ordre des regles, a l'emission de la facture :

1. **Entreprise non assujettie** : aucune ligne ne porte de TVA, meme si l'article en fixe une.
   La facture porte `tvaApplicable: false` — sans cette mention, un total a zero ne se distingue
   pas d'un calcul qui n'a pas eu lieu, et c'est une indication qui doit figurer sur le document.
2. **Taux porte par l'article** : il l'emporte. C'est ainsi qu'un produit exonere ou a taux reduit
   reste une exception, portee la ou elle a un sens.
3. **A defaut, le taux de l'entreprise.**

Le taux n'est donc plus exige a la creation d'un article. Une entreprise enregistree sans precision
est assujettie a **19,25 %**, le taux en vigueur au Cameroun.

L'entreprise d'une vente vient du compte connecte (voir le cloisonnement ci-dessous). Une vente qui
n'en a aucune — cas d'un compte non rattache — facture sur le seul taux de l'article.

## Corriger une vente

Une vente a deja sorti sa marchandise : contrairement a une commande, on ne peut pas reecrire une
ligne et s'en tenir la. Chaque correction ecrit un mouvement de compensation.

```
GET    /gestiondestock/v1/ventes/{id}/lignes
POST   /gestiondestock/v1/ventes/{id}/annulation
PATCH  /gestiondestock/v1/ventes/{id}/lignes/{idLigne}?quantite=5
DELETE /gestiondestock/v1/ventes/{id}/lignes/{idLigne}
```

Augmenter une quantite sort le complement, et **echoue si le magasin ne l'a pas** — c'est le
comportement voulu ; diminuer remet la difference. L'annulation rend toute la marchandise et
marque la vente **sans l'effacer** : une recette encaissee puis rendue doit pouvoir se retrouver.
Une vente annulee ne se corrige plus, sous peine de rendre deux fois.

```
GET  /gestiondestock/v1/mouvements/stockreel/{idArticle}
GET  /gestiondestock/v1/mouvements/article/{idArticle}
POST /gestiondestock/v1/mouvements/entree
POST /gestiondestock/v1/mouvements/sortie
```

## Cycle de vie des commandes

```
EN_PREPARATION ──> VALIDEE ──> PARTIELLEMENT_LIVREE ──> LIVREE
       │              │    └──────────────────────────────┘
       │              │                 └─────────────> CLOTUREE
       └──────────────┴──> ANNULEE
```

```
PATCH /gestiondestock/v1/commandes-fournisseurs/{id}/etat/{etat}
PATCH /gestiondestock/v1/commandes-clients/{id}/etat/{etat}
```

Tant que la commande n'est pas figee, ses lignes se corrigent :

```
GET    /gestiondestock/v1/commandes-fournisseurs/{id}/lignes
POST   /gestiondestock/v1/commandes-fournisseurs/{id}/lignes
PATCH  /gestiondestock/v1/commandes-fournisseurs/{id}/lignes/{idLigne}?quantite=25
PATCH  /gestiondestock/v1/commandes-fournisseurs/{id}/lignes/{idLigne}?prixUnitaire=4500
DELETE /gestiondestock/v1/commandes-fournisseurs/{id}/lignes/{idLigne}
```

Ces operations n'ecrivent aucun mouvement de stock et n'ont rien a rattraper : la marchandise
n'entre qu'a la livraison, qui relit les lignes telles qu'elles sont a ce moment-la. Les memes
routes existent sous `/commandes-clients`.

Le `PATCH` prend `quantite`, `prixUnitaire`, ou les deux ; les deux absents, il refuse plutot que
de ne rien faire. Le prix n'est pas un detail : c'est le prix d'achat, et c'est lui qui alimente
le cout moyen de l'article, donc la valeur du magasin. Il ne se corrigeait pas — un tarif annonce
apres la saisie obligeait a retirer la ligne et a la recreer. Zero est accepte, parce qu'une ligne
se saisit parfois avant que le fournisseur n'ait annonce son prix ; negatif, non.

### Livraison partielle

Une commande se soldait d'un coup : recevoir 6 unites sur 10 obligeait a mentir en declarant tout
livre, ou a ne rien enregistrer en attendant le reste — les deux faussent le stock, et le second
plus longtemps.

```
POST /gestiondestock/v1/commandes-fournisseurs/{id}/receptions
POST /gestiondestock/v1/commandes-clients/{id}/vente-partielle

[ { "idLigne": 12, "quantite": 6 } ]
```

La quantite est celle de **cette arrivee**, pas le cumul : c'est ce qui a ete compte au
dechargement. Chaque ligne porte `quantiteLivree` et ce qui reste — `resteALivrer` cote
fournisseur, `resteAServir` cote client — un compteur global sur la commande ne dirait pas quel
article manque.

**L'etat n'est pas declare, il est constate** : tout est arrive, la commande passe `LIVREE` ; il
manque quelque chose, elle passe `PARTIELLEMENT_LIVREE` et se sert a nouveau quand le reste
arrive. Recevoir au-dela de ce qui reste attendu est refuse : ce n'est pas une livraison, c'est
une erreur de comptage ou une commande a corriger.

Declarer une commande `LIVREE` revient a recevoir tout le reliquat — le raccourci passe par la
meme operation, pour qu'un seul chemin ecrive le stock. Une commande partiellement livree ne se
corrige plus et ne s'annule plus : du stock est deja entre.

Une commande client peut donc etre servie par **plusieurs ventes**. L'index unique qui l'interdisait
est tombe avec ce lot ; ce qu'il protegeait — sortir deux fois la meme marchandise — est desormais
garanti par le reliquat.

Une commande nait `EN_PREPARATION`. `LIVREE`, `CLOTUREE` et `ANNULEE` sont **definitifs** : une
commande livree ne se deprogramme pas — la marchandise a bouge, et l'annuler laisserait le stock
mentir — et une commande annulee ne se reprend pas, on en saisit une nouvelle. C'est aussi ce qui
garantit qu'une commande fournisseur n'entre en stock qu'une fois : une seconde livraison est
refusee avant d'avoir relu la moindre ligne.

### Cloture d'un reliquat

Une commande partiellement livree dont le reste n'arrivera jamais restait bloquee dans cet etat :
elle figurait indefiniment parmi les commandes en cours, et le reliquat continuait de paraitre
attendu.

```
POST /gestiondestock/v1/commandes-fournisseurs/{id}/cloture
POST /gestiondestock/v1/commandes-clients/{id}/cloture

{ "motif": "Fournisseur en rupture, article arrete" }
```

**`CLOTUREE` n'est pas un raccourci vers `LIVREE`** : un fournisseur qui a tout livre et un qui a
fait defaut ne doivent pas se ressembler six mois plus tard. L'etat dit « on n'attend plus rien »,
pas « tout est arrive ».

Ce qui en decoule :

- **Aucun mouvement de stock.** Ce qui est arrive a ete enregistre a sa reception, ce qui manque
  n'est jamais venu. Cote client, ce qui n'a pas ete servi n'a jamais quitte le magasin : il n'y
  a rien a rendre non plus.
- **Les lignes restent intactes.** `quantiteLivree` reste en dessous de `quantite`, et l'ecart dit
  exactement ce qui n'a pas ete honore. Les raboter effacerait la seule trace du manquement. Les
  lignes de commande client remontent desormais `quantiteLivree` et `resteAServir`, que leur DTO
  ne rendait pas : le reliquat d'une commande client etait invisible de l'exterieur.
- **Le motif est obligatoire.** « On a clos » sans dire pourquoi ne sert a rien a celui qui relira
  l'historique ; `motifCloture` remonte avec la commande.
- **Seule une commande `PARTIELLEMENT_LIVREE` se clot.** Une commande dont rien n'est arrive
  s'annule — la clore laisserait croire qu'une partie est passee.
- **La route des etats ne clot pas.** `PATCH .../etat/CLOTUREE` est refuse : la cloture y
  arriverait sans motif.

Renoncer a un reliquat est reserve aux roles `ADMIN` et `MANAGER`. Le magasinier enregistre ce
qui arrive ; cesser d'attendre un fournisseur, ou de devoir a un client, est une decision.

## Facturation

Rien ne calculait de montant dans cette application : une vente portait des lignes, chacune une
quantite et un prix, et personne n'en faisait jamais la somme. Une facture est ce calcul, **fige**
au moment ou on l'emet.

```
POST /gestiondestock/v1/ventes/{id}/facture        emission
GET  /gestiondestock/v1/ventes/{id}/facture
GET  /gestiondestock/v1/factures/{id}
GET  /gestiondestock/v1/factures/numero/{numero}
GET  /gestiondestock/v1/factures?page=0&size=20&sort=dateEmission,desc
POST /gestiondestock/v1/factures/{id}/annulation
```

Ce que « fige » veut dire, et pourquoi :

- Les lignes **recopient** le code, la designation, le prix et le taux de TVA. Elles ne pointent
  pas vers l'article. Un article renomme, repricé ou supprime ne doit pas changer une facture deja
  remise au client — un test verifie qu'une facture ne bouge plus quand le prix de l'article
  change.
- Le prix retenu est celui de la **ligne de vente**, pas le prix courant de l'article : c'est
  celui auquel on a vendu.
- Le total somme les montants **deja arrondis** des lignes plutot que de repartir des quantites :
  c'est la seule facon que le total corresponde a l'addition de ce que le client a sous les yeux.
  Deux decimales, arrondi commercial, decides en un seul endroit.
- Le numero vient d'une **sequence de la base** (`FA-2026-000012`). Un compteur calcule en Java —
  « le plus grand numero plus un » — donnerait le meme numero a deux factures emises en meme
  temps.

Une vente ne se facture qu'une fois (contrainte d'unicite en base, pas un controle en Java), et
pas si elle est annulee. **Une vente facturee ne se corrige plus** : changer la vente sous sa
facture la ferait mentir. Annuler la facture rouvre la vente ; la facture, elle, reste lisible —
un numero emis puis disparu est exactement ce qu'une comptabilite ne doit pas montrer.

## Cloisonnement par entreprise

`id_entreprise` existait depuis le premier jour sur presque toutes les tables **sans que rien ne le
renseigne ni ne filtre dessus** : deux entreprises partageant cette base voyaient les articles, les
clients et les ventes l'une de l'autre.

- **L'entreprise vient du compte connecte, jamais de la requete.** Un `idEntreprise` envoye dans le
  corps est ignore : ce serait une invitation a ecrire chez le voisin.
- Les listes ne rendent que l'entreprise de l'appelant, et les recherches par code sont cloisonnees
  **des la requete** — deux entreprises peuvent employer le meme code d'article, et rien ne
  l'interdit.
- Lire, modifier ou supprimer la donnee d'une autre entreprise rend un **404**, pas un 403 :
  repondre « interdit » confirmerait son existence, et permettrait de deviner ce que le voisin
  possede en essayant des identifiants.
- `ROLE_SUPER_ADMIN` regarde au-dela d'une entreprise : c'est l'editeur, celui qui les cree, pas le
  gerant. `ROLE_ADMIN` administre la sienne.

Tout cela est decide en un seul endroit, `config/security/Cloisonnement`, pour que la reponse soit
la meme partout.

Trois cas donnent « pas d'entreprise », et ils ne veulent pas dire la meme chose : le
super-administrateur, qui voit tout ; un compte sans entreprise, qui ne voit que les donnees qui
n'en ont pas ; et un appel hors authentification — traitement interne ou test — ou il n'y a
personne a qui demander, et ou rien n'est filtre. Toutes les routes HTTP exigeant un compte, ce
dernier cas ne se presente pas a travers l'API.

## Ouvrir une entreprise

```
POST /gestiondestock/v1/entreprises/inscription
```

```json
{
  "entreprise":      { "nom": "...", "registreCommerce": "...", "email": "...", "tel": "..." },
  "administrateur":  { "username": "...", "email": "...", "motdepasse": "...", "nom": "...", "prenoms": "..." }
}
```

L'entreprise et le compte qui l'administrera se creent **ensemble**, dans la meme transaction : un
identifiant deja pris annule l'entreprise plutot que de la laisser derriere, orpheline. Avant, il
fallait creer l'entreprise, creer un compte, puis les rattacher — et cette derniere etape n'etait
possible qu'en modifiant la base.

L'administrateur nait rattache, actif, avec `ROLE_ADMIN` et son mot de passe chiffre.

Qui peut le faire : le **super-administrateur**, ou n'importe qui sur une installation qui ne
compte encore aucune entreprise — il faut bien creer la premiere, et personne ne peut alors
l'autoriser. C'est la meme regle que pour le tout premier compte.

### Amorcage d'une installation

Le **premier compte** cree par `/api/auth/signup` sur une base vierge recoit `ROLE_SUPER_ADMIN` :
celui qui installe l'application est l'editeur, et sans ce rang personne ne pourrait ouvrir
d'entreprise. Sur une installation deja en service, la migration `V12` promeut le compte le plus
ancien **non rattache a une entreprise** — celui qui a installe, et non l'employe d'un client. Si
tous les comptes appartiennent deja a une entreprise, elle ne promeut personne : mieux vaut cela
que de promouvoir le mauvais.

## Administration des comptes

```
GET    /gestiondestock/v1/users/all
GET    /gestiondestock/v1/users/{id}
POST   /gestiondestock/v1/users/create
PATCH  /gestiondestock/v1/users/{id}/roles                    remplace les roles
PATCH  /gestiondestock/v1/users/{id}/actif/{actif}            ouvre ou ferme l'acces
PATCH  /gestiondestock/v1/users/{id}/motdepasse               reinitialisation
PATCH  /gestiondestock/v1/users/{id}/entreprise/{idEntreprise} rattachement (SUPER_ADMIN)
PATCH  /gestiondestock/v1/users/moi/motdepasse                son propre mot de passe
```

- Un compte cree **rejoint l'entreprise de son createur**, y compris par `/api/auth/signup`. Avant,
  tout compte naissait sans entreprise et voyait donc les donnees qui n'en ont pas, au lieu de
  celles de la maison qui l'embauche.
- Le mot de passe est **chiffre au passage** et n'est jamais rendu : `fromEntity` recopiait
  l'empreinte BCrypt dans le DTO, et la liste des comptes la livrait pour chacun.
- Un compte **se ferme, il ne se supprime pas** : l'employe parti reste l'auteur des ventes qu'il a
  saisies. Un compte ferme ne se connecte plus — `isEnabled` renvoyait `true` en dur.
- On ne ferme pas son propre acces, sans quoi une entreprise se retrouverait sans personne pour
  rouvrir.
- Les roles se **remplacent** : la liste envoyee est l'etat vise, ce qui permet d'en retirer un.
  Seul le super-administrateur accorde son propre rang — un administrateur qui se l'attribuerait
  sortirait de son entreprise par la porte de derriere.
- Changer son mot de passe exige l'ancien ; le reinitialiser ne le demande pas, et c'est un geste
  d'administrateur. Huit caracteres au minimum.

## Reglement des factures

```
POST   /gestiondestock/v1/factures/{id}/reglements
GET    /gestiondestock/v1/factures/{id}/reglements
DELETE /gestiondestock/v1/factures/{id}/reglements/{idReglement}
```

```json
{ "montant": 5000, "mode": "MOBILE_MONEY", "reference": "MP260921.1432.A12345" }
```

Une facture etait emise ou annulee, jamais reglee : rien ne disait ce qui avait ete encaisse, ni ce
qui restait du.

- **Les paiements partiels sont la regle** : un acompte a la commande, le solde a la livraison.
  Chaque facture porte `montantRegle`, `resteAPayer` et un statut — `IMPAYEE`,
  `PARTIELLEMENT_REGLEE` ou `REGLEE` — deduits a la lecture. Rien n'est tenu a jour sur la facture :
  une colonne « deja paye » se desynchronise au premier traitement interrompu, une somme de
  mouvements non. C'est le meme choix que pour le stock.
- Le **mode** dit ou aller verifier que l'argent est bien arrive : especes en caisse, mobile money
  par son numero de transaction, cheque qui peut revenir impaye. `ESPECES`, `MOBILE_MONEY`,
  `VIREMENT`, `CHEQUE`, `AUTRE`.
- Ce qui **depasse le reste a payer est refuse** : un trop-percu est une erreur de saisie, pas une
  situation a enregistrer.
- La date est celle de l'encaissement, jamais celle que l'appelant declare — antidater un
  reglement deplacerait une recette d'un exercice a l'autre.
- Un reglement **ne se modifie pas, il se reprend** (cheque impaye, erreur de saisie), et c'est un
  geste comptable.
- **Une facture deja encaissee ne s'annule pas** sans reprendre ses reglements : sinon de l'argent
  recu resterait sans rien en face.

La liste des factures porte le reste a payer de chacune, charge en une seule requete — les
demander facture par facture ferait une requete par ligne affichee.

## Payer avec Xen

Xen est le portefeuille commun des applications (`E:\ProjetSpring\XenProject2`). Au comptoir, la caisse
montre un QR, le client le scanne avec son application Xen et paie ; le gerant regle son abonnement de la
meme facon. Decisions du 22/12/2026 : commission de 1 % a la charge du commerce, prelevee par Xen.

- **Rien n'est regle tant que Xen ne l'a pas dit.** La facture d'abord, puis le QR de ce qui reste du. Le
  client accepte, `PaiementsXen` encaisse et ecrit le reglement `XEN`. On ne peut pas en saisir un a la main.
- **Un seul QR a la fois** par facture, valable dix minutes. Tant qu'il est affiche, tout autre reglement et
  l'annulation de la facture sont refuses : le client pourrait payer deux fois.
- **La caisse peut se fermer au milieu** : toutes les trente secondes, la reprise termine les paiements en
  attente. L'argent bloque pour une facture reglee entre-temps est rendu au client.
- **Des francs entiers** : 2 443,40 F se paient 2 443 F, et la facture est soldee.
- **Reprendre un reglement Xen rembourse le client**, depuis le compte Xen du commerce. Solde trop court : refuse,
  et rien n'est repris. La commission de 1 % n'est pas rendue au commerce.
- **En ligne seulement**, comme le bon d'achat.
- Le gerant active Xen dans « Compte Xen » en donnant son numero : c'est lui qui peut retirer l'argent. L'editeur
  a le meme ecran, pour les abonnements. Le commerce deja ferme (abonnement echu depuis plus de sept jours) ne peut
  pas entrer pour payer : l'editeur enregistre son paiement a la main.

Configuration : `XEN_ADRESSE` et `XEN_SECRET` (compte technique `app-stock` du Keycloak de Xen). Vides, aucun ecran
n'en parle. Tests : `PaiementXenTest`.

## Etat du stock

```
GET /gestiondestock/v1/stock/etat
GET /gestiondestock/v1/stock/inventaire?page=0&size=20
GET /gestiondestock/v1/stock/alertes
```

```json
{
  "nombreArticles": 42, "nombreEnRupture": 3, "nombreSousSeuil": 5,
  "valeurAuCout": 1250000, "nombreSansCoutConnu": 2,
  "valeurAuPrixDeVente": 1875000
}
```

Le pendant de l'etat de caisse, cote marchandise : la caisse dit ce qui est entre, celui-ci dit ce
qui dort en rayon. Le stock se lisait article par article — personne ne pouvait dire ce que valait
l'ensemble, ni quels articles s'epuisaient.

**Deux valorisations, parce qu'elles ne repondent pas a la meme question.** `valeurAuCout` est ce
que la marchandise a coute, deduit des **receptions** de commandes fournisseur ;
`valeurAuPrixDeVente` est ce qu'elle rapporterait si elle se vendait. Confondre les deux fait
passer une marge pour un avoir.

- Le cout est **moyen**, pas celui du dernier achat : un dernier achat portant sur une petite
  quantite a un prix exceptionnel valoriserait tout le stock a ce prix-la.
- Un article jamais achete par une commande — approvisionne a la main — n'a **pas de cout connu**,
  et sa valeur au cout reste vide. `nombreSansCoutConnu` le dit : sans ce compte, une valorisation
  partielle passerait pour complete.
- Une commande dont rien n'est arrive ne donne aucun cout : la marchandise n'est pas la, son prix
  n'a encore rien coute.
- **Ce qui compte est ce qui est entre, pas ce qui a ete commande.** Le calcul ne regardait que
  les commandes soldees (`etat = LIVREE`), et suivait `quantite`. Une livraison partielle faisait
  donc entrer douze sacs en magasin sans leur donner de valeur — et la clôture de son reliquat les
  y laissait a zero pour toujours. Le magasin portait de la marchandise valorisee a rien, et
  l'ecart ne se voyait nulle part. Il suit desormais `quantiteLivree`, sans regarder l'etat : une
  ligne dont rien n'est arrive s'exclut d'elle-meme, puisque sa quantite livree vaut zero. Trouve
  en faisant le parcours complet dans l'application, pas en relisant le code.

**Seuil d'alerte** (`seuilAlerte` sur l'article, facultatif). Chaque ligne porte un statut :

| Statut | Ce qu'il veut dire | Ce qu'il appelle |
|---|---|---|
| `NEGATIF` | il est sorti plus que le magasin n'avait recu | un comptage sur l'etagere |
| `RUPTURE` | plus rien | une commande au fournisseur |
| `SOUS_SEUIL` | sous le seuil fixe | une commande au fournisseur |
| `SUFFISANT` | au-dessus du seuil | rien |
| `SANS_SEUIL` | article non surveille | rien |

`SANS_SEUIL` n'est pas un defaut : beaucoup d'articles n'ont pas a etre surveilles, et les
confondre avec ceux qui vont bien ferait croire a une surveillance qui n'existe pas.

`NEGATIF` est apparu avec la vente hors ligne : tant que toutes les sorties etaient refusees
au-dela du stock, il ne pouvait pas exister et se confondait avec `RUPTURE`. Il est vrai quel que
soit le seuil — un article non surveille peut y tomber.

`/stock/alertes` rend ces trois premiers statuts : ce qu'il faut recommander, et ce qu'il faut
compter.

## Etat de caisse

```
GET /gestiondestock/v1/caisse/etat                                 la journee en cours
GET /gestiondestock/v1/caisse/etat?debut=2026-09-01&fin=2026-09-30
GET /gestiondestock/v1/caisse/reglements?debut=...&fin=...&page=0&size=20
```

```json
{
  "debut": "2026-09-21", "fin": "2026-09-21",
  "total": 15000, "nombreReglements": 3,
  "parMode": [
    { "mode": "ESPECES",      "total": 8000, "nombre": 2 },
    { "mode": "MOBILE_MONEY", "total": 7000, "nombre": 1 }
  ]
}
```

Les encaissements existaient sans que rien ne les additionne : savoir ce qui etait entre dans la
journee demandait d'ouvrir les factures une par une.

- **Le detail par mode n'est pas une curiosite, c'est ce qui permet de verifier** : les especes se
  comptent dans le tiroir, le mobile money se confronte au releve de l'operateur, les cheques se
  comptent en nombre. Un total global, seul, ne se controle contre rien.
- Sans dates, **la journee en cours** — c'est la question du soir, quand on ferme.
- Le total est la somme des lignes affichees, et non une requete de plus : il correspond donc
  toujours a ce qu'on a sous les yeux. Une caisse vide rend `0`, pas une absence de reponse.
- Les journees sont des **jours civils locaux**, lus dans `app.fuseauHoraire` (`Africa/Douala` par
  defaut, `FUSEAU_HORAIRE` pour en changer). Le conteneur tourne en UTC : sans ce reglage, « la
  caisse du 21 » irait de 01h00 a 01h00 en heure locale, et les encaissements du soir compteraient
  pour le lendemain.
- La borne haute d'une periode est exclue a la seconde pres dans les deux lectures — le total et
  le detail — sans quoi les deux ne se recouperaient pas.

## Acces et roles

L'API est fermee : toute route inconnue du tableau ci-dessous exige au minimum un compte valide,
et une route ajoutee demain naitra fermee.

| Ce qu'on fait | Qui le peut |
|---|---|
| Consulter (GET) | tout compte connecte |
| Entrer ou sortir du stock | ADMIN, MANAGER, MAGASINIER |
| Faire avancer une commande (PATCH) | ADMIN, MANAGER, MAGASINIER |
| Vendre, enregistrer un client | ADMIN, MANAGER, CAISSIER |
| Corriger ou annuler une vente | ADMIN, MANAGER, CAISSIER |
| Emettre une facture | ADMIN, MANAGER, CAISSIER |
| Encaisser un reglement | ADMIN, MANAGER, CAISSIER, COMPTABLE |
| Consulter la caisse | ADMIN, MANAGER, CAISSIER, COMPTABLE |
| Consulter l'etat du stock | ADMIN, MANAGER, MAGASINIER, COMPTABLE |
| Reprendre un reglement | ADMIN, COMPTABLE |
| Annuler une facture | ADMIN, MANAGER, COMPTABLE |
| Creer articles, categories, commandes | ADMIN, MANAGER, MAGASINIER |
| Cloturer un reliquat | ADMIN, MANAGER |
| Supprimer | ADMIN, MANAGER |
| Comptes et entreprises | ADMIN |
| Voir au-dela de son entreprise | SUPER_ADMIN |

`/api/auth/signup` est reserve aux administrateurs, avec une seule exception : sur une base ou
aucun compte n'existe, la premiere inscription est libre — il faut bien creer le premier, et
personne ne peut alors l'autoriser.

## Personnel et paie

Le mode d'emploi illustre, ecrit pour les commercants : [docs/guide-personnel-et-paie.md](docs/guide-personnel-et-paie.md).
Ici, la note technique.

Une **option**, fermee par defaut : l'editeur l'ouvre commerce par commerce (icone « badge » sur
l'ecran Commerces). Fermee, le menu n'en montre rien et l'API repond `403 RH_PAIE_FERMEE` ; les
dossiers et les bulletins deja la sont gardes.

**L'equipe deja en place** (`/personnel/equipe`, `GET /rh/equipe`). Un dossier d'employe peut dire de quel
compte il est le dossier (`employe.id_utilisateur`, V50, facultatif des deux cotes). L'ecran liste les
comptes ouverts sans dossier et propose trois reponses : creer le dossier prerempli
(`POST /rh/employes?compte=`), relier un dossier existant, ou ecarter le compte (`compte_hors_personnel`).
Un dossier ressemblant — meme telephone, courriel ou nom — se propose, jamais ne se relie d'office. Le
compte lui-meme n'est jamais modifie, et le supprimer laisse le dossier et ses bulletins.

| Qui | Dossiers, contrats, conges | Salaires et paie |
|---|---|---|
| Administrateur | ecrit | ecrit, valide, rouvre |
| Gerant | ecrit | rien, et aucun montant ne lui est envoye |
| Comptable | lit | ecrit et valide |

- **`/rh`** : le dossier (CNI, numero CNPS, NIU), les contrats, le depart, les absences. Les conges
  se comptent en jours ouvrables : 1,5 par mois de service, plus l'anciennete et les enfants de
  moins de six ans d'une mere. Les fetes musulmanes ne sont pas dans le calendrier : le nombre de
  jours reste modifiable a la saisie.
- **`/paie`** : un mois se prepare en brouillon, se recalcule autant que voulu, puis se valide. Un
  bulletin valide est fige avec ses lignes ; un changement de taux ne le touche plus. Seul
  l'administrateur rouvre un mois, et tant qu'aucun salaire n'est note verse.
- **Aucun argent ne part d'ici.** Le commerce paie lui-meme et note le moyen et la reference.
- Un *acompte* est repris en entier au bulletin suivant ; une *avance* l'est par mensualites, dans la
  limite de la part saisissable du salaire (decret 94/197/PM).

### Les taux

Ils vivent dans `Bareme.java` pour le bareme livre, et dans la table des baremes quand l'editeur en
enregistre un autre (`/bareme-paie`), avec sa date d'effet. Rien n'est a redeployer quand une loi de
finances change un taux. CNPS, heures supplementaires et part saisissable viennent des decrets ;
IRPP, avantages en nature, taxe de developpement local, credit foncier, FNE et redevance
audiovisuelle, du Code general des impots, edition 2026 — les articles sont cites dans `Bareme.java`.

### Les dispenses

Deux dates du dossier les declenchent, lues au dernier jour du mois paye. La CNPS reste toujours due.

- **Carte d'invalidite** (article 124 quater) : ni IRPP, ni taxe de developpement local, ni credit
  foncier, ni FNE, tant que la carte est valable. Le dossier previent avant qu'elle n'expire.
- **Premier emploi** (article 105) : le commerce ne doit ni sa part du credit foncier ni le FNE, pendant
  trois ans. L'application verifie l'age ; le diplome et le regime fiscal du commerce, non.

La liste des beneficiaires se transmet a l'administration fiscale : elle n'est pas produite ici.

### Ce que la paie ne fait pas

- Pas de fichier DIPE : le classeur Excel donne les montants a declarer, pas le format officiel.
- Pendant un conge annuel, le salaire est maintenu ; l'allocation legale (1/16 de la remuneration de
  la periode de reference) n'est pas calculee a part.
- Ni indemnite de licenciement, ni solde de tout compte.
- L'impot sur un revenu exceptionnel (article 65 bis) n'est pas calcule a part.

## Impots et bilans

Le mode d'emploi illustre, ecrit pour les commercants : [docs/guide-impots-et-bilans.md](docs/guide-impots-et-bilans.md).
Ici, la note technique (paquet `fiscal/`, migration V49).

Une **option** a part, fermee par defaut, sans lien avec celle de la paie : `403 FISCALITE_FERMEE` tant
que l'editeur ne l'a pas ouverte. Reservee a l'administrateur et au comptable, parce que la masse des
salaires s'y lit ; revenir sur une declaration notee faite revient a l'administrateur seul.

- **`LecteurChiffres`** lit tout, mois par mois et tous sites confondus. Les ventes sont celles de
  « Ventes et marge » (hors taxe, au jour de la vente), la TVA celle de « Comptabilite » (au jour de la
  facture). Une vente sans facture compte dans les ventes et pas dans la TVA : l'ecran le signale.
- **`CalculFiscal`** porte les regles, sans base ni date du jour ; les articles du Code general des
  impots, edition 2026, y sont cites. Un changement de loi se fait ici, et se redeploie.
- **`/declarations`** se recalcule a chaque lecture. Notee faite, une declaration est recopiee avec ses
  lignes et ne bouge plus ; si les chiffres changent ensuite, `montantActuel` montre l'ecart. Les TVA
  se notent dans l'ordre, puisque le credit d'un mois passe au suivant.
- **`/depenses`** : la part de TVA recuperable et son mois (`mois_tva`) s'ecrivent avec la depense. Une
  facture retrouvee apres la declaration de son mois se deduit au premier mois encore ouvert, et une
  depense dont la TVA est declaree ne se modifie plus.
- **`/bilan`** : ventes, cout des ventes, demarque, depenses, sorties de caisse, salaires des paies
  validees. Les marchandises comptent quand elles se vendent, jamais quand elles s'achetent ; le
  materiel n'est pas amorti. Ce n'est pas le bilan OHADA.

Deux choix que la loi ne tranche pas : la part trimestrielle de l'IGS (un quart du tarif au rythme de
l'annee, solde au quatrieme trimestre) et l'impot du mois dans le bilan (2,2 % au reel, un douzieme du
tarif a l'IGS). Ne sont pas traites : le solde de l'impot sur les benefices, les marges administrees,
les retenues a la source des clients, la facturation electronique de l'administration.

Tests : `CalculFiscalTest`, `ImpotsEtBilansTest`.

## Comptes et factures fournisseurs

Le mode d'emploi illustre, ecrit pour les commercants :
[docs/guide-comptes-et-fournisseurs.md](docs/guide-comptes-et-fournisseurs.md). Ici, la note technique
(paquet `tresorerie/`, migration V51). Ouvert a tous les commerces, sans option ; `/tresorerie/**` est
reserve a l'administrateur et au comptable.

- **Aucun solde n'est stocke.** `Mouvements` reunit en une requete tout ce qui fait bouger l'argent
  (reglements, sorties et ecarts de caisse, depenses, salaires, avances, fournisseurs, operations) et
  le solde se calcule a la lecture, a partir du montant et du jour de depart du compte.
- **`affectation_moyen`** dit quel compte recoit un moyen de paiement, et depuis quel jour. Changer de
  banque ne deplace pas le passe. Un moyen sans compte est signale, jamais perdu.
- **Une facture ecrit sa depense** : le bilan, la TVA recuperable et le classeur la lisent la, et elle ne
  se corrige que depuis la facture. Payee au tiroir, elle cree la sortie de caisse, que le bilan ne
  recompte pas.
- **Une commande recue sans facture** est proposee. Les anciennes se reprennent « deja payees », sans
  toucher aucun solde, ou « encore dues ».

Regles du Code general des impots, edition 2026 : especes a partir de 100 000 F (articles 8 bis et 143),
retenue de 10 % sur les loyers (articles 87 et 88), retenue de 5,5 % sur les honoraires (article 92 bis),
TVA d'un service recuperable a son paiement (articles 134 et 143), precompte sur achats (article 21).
La retenue de TVA de l'article 149 n'est pas traitee : elle ne vise que l'Etat et les entreprises d'une
liste ministerielle. La commission de Xen n'est pas deduite du compte Xen : elle se corrige a la main.

Tests : `ComptesEtFournisseursTest`.

## Tests

```bash
./mvnw test
```

240 tests. Les tests d'integration montent leur propre PostgreSQL par Testcontainers et **exigent un
demon Docker actif** ; sans lui, l'echec porte sur l'environnement et non sur le code. Ils n'ont en
revanche plus besoin d'une base installee sur la machine.

Le conteneur de test demarre une fois pour toute la campagne, dans un bloc statique plutot que par
`@Container` : JUnit arrete un `@Container` a la fin de chaque classe, quand Spring, lui, reutilise
ses contextes en cache — la classe suivante se connectait alors a une base disparue.

## Premiers appels

```bash
# Creation d'un compte
curl -X POST http://localhost:9092/api/auth/signup -H 'Content-Type: application/json' \
  -d '{"username":"gerant","email":"gerant@exemple.test","password":"MotDePasse123!","role":["admin"]}'

# Connexion : renvoie le jeton d'acces et le jeton de rafraichissement
curl -X POST http://localhost:9092/api/auth/signin -H 'Content-Type: application/json' \
  -d '{"username":"gerant","password":"MotDePasse123!"}'

# Qui suis-je : le compte porte par ce jeton, ses roles, son entreprise
curl http://localhost:9092/gestiondestock/v1/users/moi -H "Authorization: Bearer $JETON"
```

## Authentification

```
POST /api/auth/signin     identifiant + mot de passe → jeton d'acces + jeton de rafraichissement
POST /api/auth/refresh    { "refreshToken": "..." } → un nouveau couple
POST /api/auth/logout     { "refreshToken": "..." } → ce jeton cesse de valoir
GET  /gestiondestock/v1/users/moi
```

Le jeton d'acces vaut **une heure** (`JWT_EXPIRATION_MS`), le jeton de rafraichissement **trente
jours** (`JWT_REFRESH_EXPIRATION_MS`).

Pourquoi deux jetons plutot qu'un seul de 24 h, comme avant : **un JWT ne se revoque pas**. Signe,
il vaut jusqu'a son expiration, et fermer un compte ne le rappelle pas — un employe renvoye
gardait ses acces jusqu'au lendemain. Le jeton de rafraichissement, lui, vit en base. C'est lui
qui se revoque, et c'est ce qui permet de rendre le jeton d'acces court sans obliger un caissier a
se reconnecter chaque heure.

Ce qui en decoule :

- **Chaque echange remplace le jeton.** Le precedent est revoque, pas supprime.
- **Un jeton remplace qui revient ferme tout le compte.** Il ne devait jamais revenir : le client
  qui l'a echange en a recu un autre. S'il revient, une copie circule.
- **Un jeton deconnecte qui revient ne ferme rien d'autre.** C'est un onglet reste ouvert ou une
  requete differee, pas un vol. Confondre les deux couperait la caisse du comptoir parce que
  quelqu'un s'est deconnecte de son telephone. C'est pourquoi la revocation garde son motif.
- **Se deconnecter ne ferme que son appareil.** Les autres sessions du compte continuent.
- **Fermer un acces, reinitialiser ou changer un mot de passe ferme toutes les sessions.**

`GET /users/moi` manquait, et c'est le front qui le payait : au rechargement d'une page, il a un
jeton mais aucun moyen de redemander a qui il appartient. Il devait croire son stockage local, et
gardait donc le menu d'un role retire jusqu'a l'expiration du jeton.

## Le front

Une application Angular 22, dans `frontend/`. Elle parle a l'API decrite plus haut et n'a pas de
base a elle.

```bash
cd frontend
npm install
npm start          # http://localhost:4200, avec un proxy vers l'API
npm run api:types  # regenere les types TypeScript depuis la specification OpenAPI
npm run build      # production, dans frontend/dist/
```

### Le vrai sujet n'est pas « responsive »

« Utilisable sur mobile et sur PC » se traduit mal en « un ecran qui retrecit ». Six roles font
six metiers differents, et chacun a deja son terrain.

| Role | Ou il est | Ecran naturel |
|---|---|---|
| CAISSIER | debout, au comptoir | telephone ou tablette |
| MAGASINIER | dans les rayons, au quai | telephone |
| COMPTABLE | assis, au bureau | PC — tableaux, exports |
| MANAGER / ADMIN | bureau | PC surtout |

D'ou deux dispositions et non une mise en page qui retrecit : sur telephone, les gestes de tous
les jours dans une barre en bas, sous le pouce ; sur un ecran large, tout le menu dans une
colonne a gauche. **Le menu vient du role**, et chacun arrive a la connexion sur l'ecran ou il
travaille — le caissier sur la vente, le magasinier sur le stock. Un accueil commun obligerait
chacun a un clic de plus, tous les matins.

### Les types viennent de l'API

`npm run api:types` regenere `src/app/api/schema.d.ts` depuis `/api-GestionStock`, sur l'API
locale lancee avec `SWAGGER_ACTIF=true`. Aucun DTO
n'est recopie a la main : recopier est le plus sur moyen de laisser diverger, et le jour ou le
backend ajoute un champ personne ne s'en apercoit cote front.

Le generateur s'appelle par `npx` plutot que d'etre installe : il exige TypeScript 5 quand
Angular 22 en fournit 6, et ce n'est qu'un outil de generation — rien n'en depend a l'execution.

### L'authentification

Les deux jetons vivent dans le stockage local : sans cela, recharger la page deconnecterait, ce
qui est intenable sur un telephone. Un intercepteur pose le jeton sur chaque requete et renouvelle
celui qui a expire.

**Un seul renouvellement a la fois.** Au demarrage, l'application lance volontiers cinq requetes
d'un coup ; si le jeton a expire pendant la nuit, les cinq recoivent un 401 en meme temps. Sans
verrou, elles demanderaient cinq rafraichissements : le premier reussirait, les quatre autres
presenteraient un jeton deja remplace — que le serveur tient pour une copie volee, et qui ferme
tout le compte.

Les roles sont conserves localement pour dessiner le menu sans attendre un aller-retour, mais ils
ne font pas autorite : `GET /users/moi` les redemande a chaque demarrage. Un role retire pendant
la nuit disparait donc du menu au premier chargement du matin.

Les gardes de route sont **une commodite de navigation, jamais une securite** : c'est l'API qui
refuse ce qu'elle doit refuser. Un front ne protege rien — il tourne sur la machine de celui
qu'il pretend limiter.

### L'apparence

Le theme est construit autour d'un vert profond — la couleur des enseignes de quincaillerie — avec
l'ambre en accent, qui se lit naturellement comme une alerte de stock sans qu'on ait a
l'expliquer. Le bleu par defaut d'Angular Material ne disait rien de personne.

`density: -2` resserre les composants : un magasinier a besoin de voir dix articles a l'ecran,
pas quatre. La densite par defaut est pensee pour des formulaires, pas pour des listes qu'on
parcourt toute la journee. `color-scheme: light dark` fait suivre le reglage du telephone.

Les attentes sont des **squelettes** et non des barres de progression : un squelette montre la
forme de la liste avant qu'elle n'existe, et l'ecran ne sursaute pas quand les donnees tombent.

### L'accueil

Ce qu'on voit en arrivant : la caisse du jour, la valeur du magasin, ce qui manque, les dernieres
factures et l'encaisse par moyen de paiement.

Il manquait, et c'etait le principal reproche a faire a cette interface : un gerant se connectait
pour tomber sur un ecran de caisse. Aucune route nouvelle n'a ete necessaire — `/stock/etat` et
`/caisse/etat` existaient depuis leurs lots respectifs, et personne ne les lisait.

Le caissier et le magasinier n'y ont pas acces : ce qu'ils y liraient ne les regarde pas, et les
conduirait a un clic de plus avant l'ecran ou ils travaillent.

### Les trois ecrans du terrain

Ceux qu'on fait cent fois par jour, ecrits mobile d'abord et non retrecis depuis le bureau.

**Vendre** (`/comptoir`). Deux volets sur grand ecran, le catalogue a gauche et le ticket a
droite, comme sur une caisse ; tout s'empile sur telephone, ou le caissier tient l'appareil d'une
main. Les articles sont des tuiles qu'on vise au doigt, pas des lignes de liste. Le panier se
construit article par article : on ne connait pas ce qu'un
client achete avant qu'il ait pose son dernier article. Rien ne part au serveur avant le bouton
final — une vente a moitie enregistree serait pire que pas de vente. Passer deux fois le meme
article veut dire « deux unites », pas « deux lignes ». Le total et le bouton restent colles
au-dessus de la barre de navigation, pour ne pas obliger a faire defiler un long panier avant de
vendre. La vente porte deja une `referenceClient` : reposter la meme rend la vente enregistree au
lieu d'en creer une seconde.

Le comptoir ne propose que ce qui se vend : `GET /mouvements/disponibles` rend, pour le site actif et en
unites de base, le stock moins les reservations et les lots a DLC depassee — la regle que la vente
applique ensuite (`DisponibleAuComptoirTest` tient les deux ensemble). Les ruptures sont cachees, le « + »
s'arrete au stock, et l'encaissement attend qu'un ticket trop gros soit corrige. Le stock est relu a
l'ouverture, au changement de site, avant l'encaissement, apres chaque vente et chaque minute. Hors ligne,
ou si cette lecture echoue, rien n'est limite : le serveur reste seul juge.

**Stock** (`/stock`). Un vrai tableau sur grand ecran — le comptable compare des colonnes, et lui
servir des cartes empilees l'obligerait a faire defiler pour additionner de tete — et des cartes
sur telephone, ou six colonnes ne tiennent pas. Un magasinier debout dans les rayons
cherche un article precis et veut savoir combien il en reste ; lui servir le tableau de
valorisation du comptable sur cinq pouces ne l'aiderait pas. Le statut se lit d'un coup d'oeil, et
un stock negatif s'affiche en rouge — c'est lui qui reclame un comptage.

**Achats** (`/achats`). Voir plus bas : c'est le seul ecran du terrain qui a deux moments, et il
merite sa section.

La frappe des recherches est temporisee de 300 ms : un caractere par requete ferait huit
allers-retours pour « ciment », ce qui se voit sur une connexion de telephone.

Les messages d'erreur de l'API sont montres tels quels. « La quantite recue depasse ce qui reste
attendu : 4 attendus, 6 recus » dit ce qu'il faut faire ; le remplacer par « une erreur est
survenue » effacerait la seule information utile a celui qui est devant l'ecran.

### Les achats

**Achats** (`/achats`). L'ecran s'appelait « Receptions » et ne savait que la moitie du travail :
il recevait une commande, il n'en passait pas. Approvisionner le magasin depuis l'application
etait donc impossible — la seule facon de creer une commande fournisseur etait d'appeler l'API a
la main. C'etait le dernier trou du parcours.

Une bascule, deux moments de la meme chose :

- **En preparation** : les brouillons, qu'on compose et qu'on corrige.
- **A recevoir** : les commandes passees, dont on attend la marchandise.

Ce qui est livre, annule ou cloture n'y figure pas : c'est de l'historique, et il n'y a rien a y
faire. La vue par defaut est « a recevoir », parce qu'on decharge un camion tous les jours et
qu'on passe une commande de temps en temps ; elle vit dans l'URL, pour que revenir d'une commande
retrouve l'onglet qu'on avait ouvert.

**Composer une commande** (`/achats/nouvelle`, puis `/achats/{id}`). Le fournisseur d'abord —
une commande se passe chez quelqu'un — puis les articles, cherches au code ou a la designation.
La reference est pre-remplie (`BC-20260922-0714`) : la faire saisir reviendrait a demander
d'inventer un numero unique avant d'avoir commence.

**Le prix saisi est le prix d'achat, et c'est le point a ne pas manquer.** Il alimente le cout
moyen de l'article, donc la valeur du magasin au bilan. Le pre-remplir avec le prix de vente du
catalogue — ce qui serait commode — gonflerait silencieusement la valorisation, et personne ne
s'en apercevrait avant l'inventaire. Le champ reste donc vide, son libelle dit ce qu'il attend, et
une ligne sans prix empeche de passer la commande.

Deux facons d'enregistrer, selon le moment :

- Une commande **neuve** se compose en local et part d'un seul envoi, lignes comprises. Tant
  qu'elle n'est pas enregistree, la fermer ne laisse rien derriere — ni commande vide, ni
  reference reservee pour rien.
- Un **brouillon deja enregistre** se corrige ligne par ligne, comme l'API le permet. Chaque
  correction part quand on quitte le champ, jamais a chaque frappe : le prix « 4 » n'a pas a etre
  enregistre en chemin vers « 4500 ».

Passer la commande (`PATCH /{id}/etat/VALIDEE`) la fige : ses lignes ne bougent plus, et elle
passe dans « a recevoir ». Ouvrir `/achats/{id}` sur une commande deja passee renvoie a sa
reception plutot que de montrer un formulaire que l'API refusera.

**Recevoir** (`/achats/{id}/reception`). Ce qu'on saisit est la quantite de **cette arrivee**,
jamais le cumul — demander un cumul obligerait a faire une soustraction de tete devant un camion.
« Tout recu » remplit chaque ligne avec ce qui reste attendu. Une reception partielle relit la
commande aussitot, pour que le reste affiche soit celui d'apres la livraison.

**Cloturer un reliquat** se fait la, sous un repli, et demande son motif : sans motif, on ne saura
plus dans six mois pourquoi ces articles n'ont jamais ete recus. Le lot qui avait ouvert la
cloture cote API n'avait pas d'ecran ; il en a un.

Le prix d'une ligne ne se corrigeait pas non plus cote API — `PATCH /{id}/lignes/{idLigne}`
n'acceptait que `quantite`. Il accepte desormais `quantite`, `prixUnitaire`, ou les deux ; une
requete qui ne demande aucun changement est refusee. Un tarif annonce apres la saisie de la
commande obligeait sinon a retirer la ligne et a la recreer.

### Le catalogue

**Articles** (`/articles`) et **categories** (`/categories`). C'est le point de depart : sans
article, il n'y a rien a vendre, rien a recevoir, rien a compter.

Deux partis pris, tires de la facon dont on remplit un catalogue — assis, par lots, rarement un
seul article :

- **La recherche precede le bouton de creation.** Le code d'un article est unique, et le risque
  quand on saisit vingt references d'affilee n'est pas la faute de frappe mais le doublon.
- **Le volet reste ouvert apres l'enregistrement d'un nouvel article.** Il se vide et garde la
  categorie, puisqu'on saisit en general plusieurs articles du meme rayon ; le refermer a chaque
  fois couterait vingt clics pour vingt articles.

Le prix TTC se calcule sous les yeux a mesure qu'on saisit le prix HT et le taux : c'est celui
qu'on annonce au client, et le refaire de tete a chaque reference est une erreur qui attend.

Les etats vides disent quoi faire plutot que de constater : un catalogue vide sans categorie
renvoie vers les categories en expliquant qu'un article ne peut pas exister sans elle, et une
recherche infructueuse propose de creer l'article cherche.

Une seule entree de menu pour les deux ecrans : on cree cinq categories une fois pour toutes, la
ou l'on ajoute des articles toute l'annee.

### Le repertoire

**Clients** (`/clients`) et **fournisseurs** (`/fournisseurs`), sur un seul ecran.

Ils ont exactement la meme forme — un nom, un prenom, un courriel, un numero, tous les quatre
exiges par l'API — et deux ecrans identiques finiraient par diverger, l'un ayant un champ que
l'autre n'a pas sans que personne sache pourquoi.

Mais deux metiers, et c'est ce qui decide de la bascule : le caissier enregistre un client qui se
presente au comptoir, le magasinier un fournisseur qui livre. L'API leur ouvre des droits
differents, et l'ecran ne montre donc que l'onglet qu'on peut reellement utiliser — en montrer un
qui rendra 403 serait une promesse qu'on ne tient pas. Deux adresses malgre tout, pour qu'un lien
ou un signet mene a l'onglet attendu.

L'API nomme les memes champs differemment (`prenoms`/`numTel` chez le client, `prenom`/`tel` chez
le fournisseur) et le chemin est au pluriel pour l'un, au singulier pour l'autre. La traduction
vit dans le service, en un seul endroit, plutot que d'infecter le formulaire.

### Les trois ecrans de bureau

Ceux du comptable et de l'administrateur : des tableaux, des filtres, et le detail dans un volet
lateral plutot que sur une autre page — on passe d'une facture a l'autre en encaissant, et
naviguer aller-retour ferait perdre sa place dans la liste a chaque fois.

**Factures** (`/factures`). Le filtre par defaut est « a encaisser », parce que c'est la question
du comptable ; le reste du total sur la page figure en tete. Le volet montre les lignes figees,
les totaux, les encaissements deja faits, et permet d'en enregistrer un nouveau. « Solder »
remplit le montant avec ce qui reste : le geste ordinaire est de solder.

**Caisse** (`/caisse`). Le total de la periode, la repartition par moyen de paiement, et le detail
encaissement par encaissement. Les periodes courantes sont des boutons plutot qu'un calendrier :
obliger a choisir deux dates pour savoir ce qu'a fait la journee serait deux clics de trop, tous
les soirs.

**Comptes** (`/comptes`). Un interrupteur par compte, et aucun bouton de suppression : fermer
plutot que supprimer, l'employe parti restant l'auteur des ventes qu'il a saisies. L'interrupteur
de son propre compte est desactive, comme le serveur le refuse deja. Les roles se remplacent en
bloc — decocher en retire un. Le mot de passe reinitialise n'est jamais envoye par courriel : il
se transmet de vive voix, et l'ecran le rappelle.

### Vendre sans reseau

Le comptoir ne s'arrete plus quand le serveur ne repond pas. La machine vit sur l'electricite et
la liaison Starlink du magasin ; les commerces qui l'utilisent a distance passent par un tunnel.
Une coupure, de part ou d'autre, ne doit pas arreter une caisse.

**Ce que l'appareil garde**, dans sa base IndexedDB (`noyau/base-locale.ts`) :

- **le catalogue** (`comptoir/catalogue-local.ts`), recopie a chaque ouverture du comptoir en
  ligne puis toutes les dix minutes. Hors ligne, la douchette et la recherche le lisent : par code
  exact, et par nom sans accents ni majuscules ;
- **l'identite du magasin**, pour le regime de TVA — qui decide du montant annonce — et l'en-tete
  du ticket ;
- **les ventes faites hors ligne** (`comptoir/file-des-ventes.ts`), avec ce que le client a paye.

Chaque copie porte le compte qui l'a faite. Un autre compte connecte sur le meme appareil — un
autre commerce — ne vend pas avec le catalogue du premier, et n'envoie pas ses ventes : l'API les
rangerait chez lui.

**Hors ligne, comment on le sait.** Pas par `navigator.onLine`, qui dit si l'appareil a une
connexion et non si le serveur est au bout. Par ce que rencontrent les requetes (`noyau/reseau.ts`) :
statut 0, delai depasse, **ou une passerelle qui repond a la place de l'application** — nginx rend
502 pendant qu'un deploiement remplace le conteneur, Cloudflare rend 502 ou 530 quand le serveur ne
repond plus au tunnel. Ce dernier cas a ete trouve a l'essai : tenu pour une reponse du serveur, il
faisait annoncer au caissier « aucun article ne porte ce code ». Hors ligne, une sonde repart toutes
les quinze secondes pour voir le retour.

**La vente.** Hors ligne, elle est ecrite sur le disque *avant* que le ticket ne sorte : si
l'appareil ne peut pas la garder, le caissier le sait avant de rendre la monnaie. Le ticket est
**provisoire** — sans numero, avec la mention que la facture suivra —, calcule avec les regles de
la facture du serveur. Une vente qui perd le reseau en cours de route (la vente est passee, pas la
facture ; ou la facture, pas l'encaissement) bascule de la meme facon : elle porte la reference
tiree au comptoir, et le serveur reprend ce qui est deja fait.

**L'envoi**, un a la fois, les plus anciennes d'abord : au retour du serveur, a la connexion du
compte, et toutes les trente secondes tant qu'il en reste. Une vente n'est effacee de l'appareil
qu'une fois la reponse du serveur recue.

Une vente **refusee** par le serveur (article supprime, horloge d'appareil tres en avance) n'est ni
renvoyee en boucle ni effacee : elle reste la, marquee, avec le motif du refus, et un bouton pour la
relancer une fois le probleme regle. L'argent est dans le tiroir ; elle ne disparait pas d'office.

La barre du haut le montre de partout — pas seulement au comptoir : le gerant qui lit l'etat de
caisse doit savoir que des ventes de l'appareil ne sont pas encore arrivees.

**Ce qui ne marche pas hors ligne.** La recherche de client : le repertoire n'est pas garde, la
vente reste anonyme. Et tout le reste de l'application — seul le comptoir vend sans reseau.

**Ouvrir l'application sans reseau** demande le service worker, donc **HTTPS** : sur
`https://stock.tontinepro.uk` ou le port 9443 du magasin. En clair (`http://…:9093`), une page
deja ouverte continue de vendre pendant une coupure, mais ne se recharge pas sans serveur.

**Verifie de bout en bout**, sur une pile jetable (base, API et front locaux) : vente en ligne,
arret de l'API, vente hors ligne de 14 310 F payee 20 000, rechargement de la page, redemarrage de
l'API. La vente est partie seule en moins de quinze secondes ; en base, la facture, le reglement de
14 310 date de l'heure de la vente, et le stock juste. Le meme envoi rejoue deux fois : ni vente, ni
facture, ni reglement de plus.

### Alertes sur l'appareil

L'ecran des notifications propose de recevoir les alertes sur l'appareil, application fermee
(`notifications/push.service.ts`, sur `SwPush` d'Angular). Chaque etat dit ce qu'il y a a faire :
permission refusee — elle se rend dans les reglages du navigateur, pas depuis la page —, HTTPS
necessaire, serveur non configure. Un clic sur la notification ouvre l'application a l'endroit de
l'alerte ; une alerte recue application ouverte fait monter la cloche aussitot. Le detail cote
serveur est dans la section Notifications.

## Notifications

Rien ne prevenait personne : un article tombait en rupture et on l'apprenait au comptoir, devant
le client ; une facture s'emettait sans que le client le sache.

```
GET   /gestiondestock/v1/notifications?nonLues=true&page=0&size=20
GET   /gestiondestock/v1/notifications/non-lues        le nombre, pour la cloche
PATCH /gestiondestock/v1/notifications/{id}/lue
PATCH /gestiondestock/v1/notifications/lues            tout marquer lu
```

Ces routes parlent du compte connecte, et de lui seul : aucun identifiant d'utilisateur dans les
chemins. Lire les notifications d'un autre n'est pas interdit, c'est impossible.

### La regle qui tient tout

**Un echec d'envoi ne fait jamais echouer une operation metier.** Une vente ne se refuse pas
parce que le serveur SMTP est tombe.

D'ou la conception : l'operation enregistre l'intention de notifier **dans sa propre
transaction** — ce qui ne peut pas rater, c'est une insertion — et la livraison vient apres, par
un autre chemin. C'est le « mouvement plutot que solde » applique aux envois.

Deux tables, parce que ce sont deux choses :

| | `notification` | `envoi` |
|---|---|---|
| Destinataire | un compte | une adresse |
| Etat | lu / non lu | a envoyer, envoye, abandonne |
| Pourquoi separees | le client qui recoit sa facture n'a pas de compte ; le magasinier prevenu d'une rupture n'a pas d'adresse a servir |

### Ce qui declenche quoi

| Evenement | Qui est prevenu | Par ou |
|---|---|---|
| Article sous son seuil, a zero, ou sous zero | ADMIN, MANAGER, MAGASINIER de l'entreprise | in-app, et Web Push sur leurs appareils abonnes |
| Facture emise | le client, s'il a une adresse | courriel |
| Compte ouvert | son titulaire | courriel |

L'alerte de stock ne se declenche que sur une **sortie** : une entree ne fait jamais baisser le
stock, et verifier apres chaque reception couterait une requete pour rien. Les trois situations
portent trois messages distincts — un stock negatif se compte sur l'etagere, une rupture et un
sous-seuil se commandent au fournisseur.

**Une alerte ne se repete pas tant qu'elle n'est pas lue.** Un article sous son seuil le reste a
chaque vente : sans cette cle de regroupement, une journee de comptoir enterrerait la boite aux
lettres sous le meme message. Une fois lue, elle peut revenir — la situation qui persiste merite
d'etre rappelee.

La cle porte l'article **et la gravite**. Sans cette seconde part, une alerte « sous le seuil »
non lue masquerait l'aggravation vers la rupture : le magasinier lirait « il reste 9 » sur un
article deja epuise. Une aggravation passe donc toujours, une repetition non.

Une notification est ecrite **par destinataire**, parce que l'etat « lu » est personnel : une
alerte que le magasinier a traitee ne doit pas disparaitre de l'ecran du gerant.

### La file des envois

Un expediteur la vide toutes les minutes (`NOTIFICATIONS_INTERVALLE_MS`).

- **Chaque envoi dans sa propre transaction.** Sans cela, le premier courriel refuse emporterait
  dans son rollback le compte-rendu de tous les autres du paquet : les reussis repartiraient au
  passage suivant, et le client recevrait sa facture plusieurs fois.
- **L'attente double a chaque echec**, d'une minute a une demi-heure. Une adresse momentanement
  injoignable retentee toutes les minutes remplit les journaux sans rien arranger.
- **Apres six tentatives, l'envoi est abandonne — pas efface.** Une facture qui n'est jamais
  partie est une question qu'on se posera, et supprimer la ligne supprimerait la reponse.

```
EMAIL_HOST=smtp.gmail.com
EMAIL_PORT=587
EMAIL_USERNAME=adresse@exemple.test
EMAIL_PASSWORD=<mot de passe d'application>
EMAIL_FROM=adresse@exemple.test
```

**Tant que `EMAIL_HOST` est vide, rien ne part et rien n'echoue** : les courriels s'accumulent
dans la file et s'enverront tels quels le jour ou les variables arrivent. Ne pas les abandonner
est volontaire — une file qui se vide dans le neant serait pire qu'une file qui attend.

Avec Gmail, `EMAIL_PASSWORD` n'est pas le mot de passe du compte mais un **mot de passe
d'application**, a generer dans les parametres de securite Google. Il ouvre l'envoi de courriels
au nom de l'adresse : c'est un secret a part entiere, et il n'a rien a faire ailleurs que dans
`.env`.

### Web Push

Une alerte de rupture qui attend que le magasinier ouvre l'application arrive trop tard : le
client est deja reparti. Un appareil abonne la recoit tout de suite, application fermee.

```
GET    /gestiondestock/v1/notifications/push/cle            la cle VAPID publique ; 204 si non configure
POST   /gestiondestock/v1/notifications/push/abonnements    corps : PushSubscription.toJSON()
DELETE /gestiondestock/v1/notifications/push/abonnements    corps : { "endpoint": "..." }
```

**Le meme chemin que les courriels.** Chaque notification ecrite pour un compte donne un envoi
`PUSH` par appareil abonne de ce compte, dans la transaction de l'operation. L'expediteur le livre
ensuite, avec les memes regles : une transaction par envoi, l'attente qui double, l'abandon apres
six essais. Le service push de Google en panne ne fait donc jamais echouer la vente qui a
declenche l'alerte. Un passage toutes les **dix secondes** (`PUSH_INTERVALLE_MS`), et non la minute
des courriels : l'alerte est faite pour arriver pendant que le client est encore au comptoir.

Ce que rend le service push decide de la suite. **404 ou 410** : l'appareil s'est desabonne,
il est oublie et l'envoi abandonne au premier essai — le retenter une heure n'apprendrait rien.
**429 et 5xx** : la file retentera. **400, 403, 413** : abandonne sans reessayer.

**Chiffre de bout en bout** (RFC 8291) : le message traverse Google, Mozilla, Apple ou Microsoft
sans qu'ils puissent le lire — une alerte de stock dit ce que vend un commerce et ce qui lui
manque. Chiffrement et signature VAPID (RFC 8292) sont ecrits avec le seul JDK, sans bibliotheque :
celles qui existent en Java ne sont plus entretenues. La justesse est verifiee contre l'exemple
publie par la RFC, reproduit au bit pres (`ChiffrementWebPushTest`), et un test d'integration joue
le navigateur : il s'abonne avec ses propres cles et dechiffre ce que le serveur depose.

**Un appareil appartient au dernier compte qui s'y est connecte.** L'abonnement est redonne au
serveur a chaque ouverture, et retire a la deconnexion : sur une caisse partagee, celui qui part
ne doit plus y recevoir ses alertes.

**Seuls les services push des navigateurs sont admis** comme adresse d'abonnement (Google, Mozilla,
Microsoft, Apple), en HTTPS et sans port. L'adresse vient de l'appelant, et le serveur ira y
deposer des messages : sans cette liste, s'abonner avec `http://192.168.1.1/…` ferait de lui un
relais vers son propre reseau.

**Il faut HTTPS.** Le service worker n'existe qu'en contexte sur : l'abonnement se fait depuis
`https://stock.tontinepro.uk` ou le port 9443 du magasin. En clair, l'ecran des notifications le
dit au lieu de proposer un bouton qui ne marcherait pas.

**Les cles**, a generer une fois et a ne jamais changer — en changer desabonne tous les appareils :

```bash
node -e 'const {generateKeyPairSync}=require("crypto");const k=generateKeyPairSync("ec",{namedCurve:"prime256v1"}).privateKey.export({format:"jwk"});const b=s=>Buffer.from(s,"base64url");console.log("VAPID_CLE_PUBLIQUE="+Buffer.concat([Buffer.from([4]),b(k.x),b(k.y)]).toString("base64url")+"\nVAPID_CLE_PRIVEE="+k.d)'
```

```
VAPID_CLE_PUBLIQUE=...
VAPID_CLE_PRIVEE=...
VAPID_SUJET=https://stock.tontinepro.uk
```

Vides, rien ne part sur les appareils et l'application ne propose pas de s'abonner. Une cle mal
recopiee fait echouer le demarrage avec son message, plutot que de passer pour une panne du service
push au premier envoi.

**Verifie de bout en bout** avec un vrai Chrome, sur une pile jetable : abonnement accepte par
Chrome aupres de Google (FCM), alerte de stock declenchee par une sortie, message accepte par FCM
cinq secondes plus tard, puis recu et dechiffre par Chrome — titre, corps et lien intacts. La
deconnexion a retire l'abonnement du serveur et du navigateur.

## CORS

L'API n'etait joignable depuis un navigateur que sur sa route de connexion — un
`@CrossOrigin(origins="*")` isole sur `AuthControler`. Le front obtenait son jeton, puis le
navigateur lui refusait tout le reste, sans que rien cote serveur ne le signale.

```
CORS_ORIGINES=http://localhost:4200,https://gestion.exemple.test
```

Des origines nommees, jamais `*` : l'etoile ouvrait l'API a n'importe quelle page du web. Les
identifiants ne sont pas autorises — l'API ne s'appuie sur aucun cookie, le jeton voyage dans
l'en-tete `Authorization`.

## Deploiement

Le serveur heberge deja plusieurs applications ; celle-ci n'en partage aucune ressource : reseau
Docker, PostgreSQL, volume et port lui sont propres (`docker-compose.prod.yml`).

Le serveur n'a ni JDK ni Maven — le Dockerfile en deux temps les apporte le temps de la
construction, et l'image finale n'embarque qu'un JRE.

`~/apps/gestionstock/source` est un **clone du depot**, et le deploiement se reduit a un `git
pull`. Il l'a longtemps ete d'une copie envoyee par `git archive` : le serveur ne savait alors pas
quelle version il portait, et la seule facon de le dire etait de comparer les fichiers un a un.

```bash
ssh jumpy@<serveur> 'cd ~/apps/gestionstock/source && git pull --ff-only'
ssh jumpy@<serveur> 'cd ~/apps/gestionstock && docker build -t gestionstock:latest ./source'
ssh jumpy@<serveur> 'cd ~/apps/gestionstock \
  && docker compose -p gestionstock --env-file .env -f source/docker-compose.prod.yml up -d'
```

Premiere installation :

```bash
ssh jumpy@<serveur> 'mkdir -p ~/apps/gestionstock && cd ~/apps/gestionstock \
  && git clone https://github.com/poudjoum/GestionStock_V2.git source'
# puis creer ~/apps/gestionstock/.env a partir de source/.env.example
```

Le compose vient du depot, et non d'une copie posee a cote : deux fichiers a garder synchronises a
la main finissent toujours par diverger — celui du serveur avait effectivement pris du retard sur
trois variables.

Le `.env`, lui, reste hors du depot : il vit dans `~/apps/gestionstock/.env`, en `chmod 600`, et
ses secrets sont generes sur le serveur (`openssl rand`) — ils n'ont jamais a transiter par un
poste de travail. D'ou le `--env-file`, le fichier n'etant plus a cote du compose.

Le depot etant public, le serveur clone sans identifiants : ni cle de deploiement, ni jeton a
renouveler.

### Deploiement au push

Les trois commandes ci-dessus n'ont plus a etre tapees : le serveur suit `master` et se deploie
des que les tests de la version poussee sont verts.

**Les tests tournent chez GitHub** (`.github/workflows/tests.yml`) : backend sur PostgreSQL
jetable, puis construction du front — un lot qui ne touche que l'Angular passerait sinon derriere
des tests de backend parfaitement verts. **Le serveur, lui, ne fait que lire cette conclusion.**

Il ne recoit rien : c'est lui qui va voir, chaque minute, par un timer systemd
(`deploy/deploiement-continu.sh`). Aucun port ouvert, aucun runner enregistre, aucun jeton
detenu. Ce choix n'est pas une commodite — un runner auto-heberge sur un **depot public** ferait
executer sur la machine de production le code de n'importe quelle pull request venue de
l'exterieur.

Trois etats a chaque reveil : `master` n'a pas bouge, rien ne se passe ; il a bouge mais ses
tests tournent ou ont echoue, rien ne se passe et le journal le dit une fois ; ses tests sont
verts, le serveur tire, construit et relance, puis verifie que l'API repond.

**Mais seulement entre 22 h et 6 h**, heure de Douala. Un deploiement remplace le conteneur de
l'API : pendant les quelques minutes de la reconstruction, la caisse ne repond plus. C'est arrive
en plein service, un caissier devant un bouton qui n'aboutissait pas. Une version poussee a 11 h
attend donc le soir, et le journal le dit une fois. `PLAGE_DEBUT`, `PLAGE_FIN` et `FUSEAU` se
changent dans le script ; `--maintenant` passe outre, pour un correctif qui presse.

Mise en place, une seule fois, sur le serveur. Une commande par ligne, sans continuation `\` : la
barre ne prolonge la ligne que si elle en est le dernier caractere, or un espace se glisse derriere
elle au copier-coller. Bash n'y voit alors plus une fin de ligne mais un argument, et la commande
se casse en morceaux dont aucun ne fait ce qu'on croit.

```bash
sudo apt install -y jq
cd ~/apps/gestionstock/source && git pull --ff-only
sudo cp ~/apps/gestionstock/source/deploy/gestionstock-deploiement.service /etc/systemd/system/
sudo cp ~/apps/gestionstock/source/deploy/gestionstock-deploiement.timer /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now gestionstock-deploiement.timer
```

Le timer est en place quand `systemctl list-timers gestionstock-deploiement.timer` le montre avec
sa prochaine echeance.


### Le super-administrateur

Le rang au-dessus des entreprises : celui qui les cree, et le seul qui voie au-dela de l'une
d'elles. `ROLE_ADMIN`, lui, administre sa seule entreprise.

Il se creait par la route d'inscription, ouverte tant que la base ne comptait aucun compte. Cela
marche une fois. Cela ne marche plus sur un serveur deja en service dont personne ne connait plus
le mot de passe. Trois variables du `.env` y repondent :

```bash
SUPER_ADMIN_USERNAME=
SUPER_ADMIN_EMAIL=
SUPER_ADMIN_MOTDEPASSE=
```

Vides, rien ne se passe — c'est l'etat d'une installation deja amorcee. Renseignees, le compte est
cree au demarrage suivant, puis **plus jamais touche**. Changer le mot de passe dans le `.env`
ensuite ne reinitialise rien : il se change dans l'application, et l'environnement n'a pas a
defaire en silence ce qu'on y a fait. Un compte qui porte deja cet identifiant sans le rang le
recoit, en revanche, puisque c'est ce qu'on demandait.

Douze caracteres au minimum, sans quoi le compte n'est pas cree et le journal le dit. Ce compte
peut tout faire, sur toutes les entreprises, et son identifiant est connu de qui lit le `.env`.
Rien de ces trois valeurs n'est ecrit dans le journal, mot de passe compris.

Apres avoir renseigne le fichier, il faut relancer le conteneur pour qu'il les lise :

```bash
docker compose -p gestionstock --env-file ~/apps/gestionstock/.env   -f ~/apps/gestionstock/source/docker-compose.prod.yml up -d app
```

Puis verifier dans le journal de l'application :

```bash
docker logs gestionstock-app 2>&1 | grep -i 'super-administrateur'
```


### Le HTTPS sur le reseau du magasin

Ce n'est pas une precaution de principe : **le navigateur reserve aux origines sures tout un pan
de ses capacites**, et l'application en depend.

`crypto.randomUUID` n'existe pas en HTTP — l'encaissement a echoue dessus en production, au moment
precis ou le client tendait son argent. Le *service worker* ne s'enregistre pas davantage :
l'application est declaree installable et capable de fonctionner hors ligne, et en clair elle n'est
ni l'un ni l'autre. Tout ce travail dort tant qu'on sert en HTTP.

Caddy assure donc la terminaison TLS devant nginx. Il a le sien, et non un site ajoute a celui d'un
autre projet de la machine : cela lierait les deux deploiements, et redeployer l'un ferait
disparaitre le site de l'autre sans prevenir.

Trois variables dans le `.env` :

```bash
SERVER_NAME=192.168.1.100
TLS_MODE=internal
HTTPS_PORT=9443
```

`internal` veut dire que Caddy signe lui-meme, avec une autorite de certification qu'il genere au
premier demarrage. Aucune autorite publique ne peut certifier une adresse privee : c'est le seul
moyen d'avoir du HTTPS sur un reseau local. En contrepartie, chaque appareil du magasin doit
installer cette autorite, une fois.

**Recuperer le certificat racine** — apres le premier demarrage de Caddy :

```bash
docker exec gestionstock-caddy cat /data/caddy/pki/authorities/local/root.crt > ~/gestionstock-ca.crt
```

**L'installer**, selon l'appareil :

Sur Windows, double-cliquer le fichier, « Installer le certificat », choisir « Ordinateur local »
puis le magasin « Autorites de certification racines de confiance ».

Sur Android, Parametres, rechercher « certificat », « Installer un certificat » puis « Certificat
CA ». L'appareil previendra que le reseau peut etre surveille : c'est le message normal, et il dit
vrai — cette autorite est la votre.

Sur iOS, ouvrir le fichier depuis Fichiers, l'installer dans Reglages, puis **activer la confiance**
dans Reglages, General, Informations, Reglages des certificats. Sans cette seconde etape, le
certificat est installe mais ignore.

**Le volume de Caddy ne se supprime pas a la legere** : il contient la clef de cette autorite. La
perdre oblige a refaire l'installation sur chaque appareil.

**Refermer les portes en clair**, une fois le HTTPS verifie depuis un appareil du magasin :

```bash
WEB_BIND=127.0.0.1
APP_BIND=127.0.0.1
```

L'application et l'API cessent alors d'etre joignables autrement que par Caddy. A ne faire
qu'apres verification — sans quoi plus personne n'entre.

**Le jour d'un vrai nom de domaine**, remplacer `TLS_MODE` par une adresse de courriel et
`SERVER_NAME` par le domaine. Caddy prend alors un certificat Let's Encrypt, et plus rien n'est a
installer sur les appareils. Attention : la machine est derriere le NAT de Starlink, et la
validation par le port 80 n'y arrivera pas — il faudra une validation par DNS, donc un fournisseur
dont l'API est accessible, et une image de Caddy compilee avec le greffon correspondant.


### Ouvrir l'application a des clients

La machine est derriere le **NAT partage de Starlink** : elle n'a pas d'adresse publique a elle, et
aucune redirection de port n'est possible. Personne ne peut initier une connexion vers elle — c'est
deja ce qui empechait GitHub de la joindre.

Un **tunnel** renverse la direction. C'est la machine qui ouvre une connexion sortante vers
Cloudflare, et le trafic des clients y redescend. Aucun port ouvert, aucune adresse publique a
louer, et le certificat est celui de Cloudflare : rien a installer sur les appareils des
commercants, contrairement a l'autorite interne du reseau local.

L'application est publiee sur **https://stock.jumpy-tech.uk** (et toujours, pendant la transition,
sur https://stock.tontinepro.uk), par un tunnel nomme `gestionstock`,
sur le meme modele que ceux de tontinepro et de HotSpot : `cloudflared` sur l'hote, une
configuration par tunnel dans `~/.cloudflared/`, une unite systemd par tunnel.

| Tunnel | Configuration | Unite systemd |
|---|---|---|
| `tontinepro` | `/etc/cloudflared/config.yml` | `cloudflared.service` |
| `hotspot` | `~/.cloudflared/hotspot-config.yml` | `cloudflared-hotspot.service` |
| `gestionstock` | `~/.cloudflared/gestionstock-config.yml` | `cloudflared-gestionstock.service` |
| `gestionstock-jumpytech` | tableau de bord Cloudflare, jeton dans `/etc/cloudflared/jumpytech.env` | `cloudflared-jumpytech.service` |

`jumpy-tech.uk` vit sur un autre compte Cloudflare que `tontinepro.uk` : un tunnel ne publiant que
les domaines de son compte, il a le sien. Il est gere depuis le tableau de bord (Zero Trust >
Networks > Tunnels) et publie toutes les applications Jumpytech du serveur, dont
`stock.jumpy-tech.uk` vers `http://127.0.0.1:9093` et `gestionstock.jumpy-tech.uk` (le site) vers
`http://127.0.0.1:9094`. La racine `jumpy-tech.uk` est le site Jumpytech. L'installation est decrite en tete de `deploy/cloudflared-jumpytech.service`.

Le relais vise `http://127.0.0.1:9093`, le nginx du front. Il est joint en clair, et ce n'est pas
une negligence : ce trafic ne quitte pas la machine. Le chiffrement public est assure par
Cloudflare jusqu'au navigateur.

**Installer l'unite** — une fois, et elle n'est pas redeployee ensuite :

```bash
cd ~/apps/gestionstock/source
cp deploy/cloudflared-gestionstock.yml ~/.cloudflared/gestionstock-config.yml
pkill -f "gestionstock-config.yml"          # le processus detache lance a la creation
sudo cp deploy/cloudflared-gestionstock.service /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now cloudflared-gestionstock
```

Le tunnel est volontairement hors de la pile de l'application. Un tunnel qui se couperait a chaque
push deconnecterait les caisses de tous les clients pendant la reconstruction, et pour rien : ce
qui change, c'est l'application derriere lui, pas le chemin qui y mene.

**Piege a la creation d'un tunnel sur ce serveur.** `~/.cloudflared/config.yml` porte
`tunnel: tontinepro`, et `cloudflared tunnel route dns <tunnel> <nom>` le lit en priorite sur le
nom passe en argument : le CNAME part alors vers le tunnel tontinepro, qui repond 404. Toujours
passer la configuration du nouveau tunnel :

```bash
cloudflared --config ~/.cloudflared/<projet>-config.yml tunnel route dns --overwrite-dns <tunnel> <nom>
```

**Dans le `.env` :**

```bash
ADRESSE_PUBLIQUE=https://stock.tontinepro.uk
```

### Le site de presentation

La page d'accueil et la documentation (`site/`) sont publiees sur
**https://gestionstock.tontinepro.uk**, par le meme tunnel `gestionstock`. Des fichiers statiques
servis par le conteneur `gestionstock-site` (nginx, port 9094), monte depuis le depot : le
deploiement continu qui tire master les met a jour, sans rien reconstruire.

Le site vit a cote de l'application et ne la connait pas : une faute ici ne touche pas la caisse.

**Le mettre en ligne** — une fois, apres le premier deploiement qui contient `site/` :

```bash
cd ~/apps/gestionstock/source
mkdir -p ~/apps/gestionstock/telechargements
cp deploy/cloudflared-gestionstock.yml ~/.cloudflared/gestionstock-config.yml
cloudflared --config ~/.cloudflared/gestionstock-config.yml tunnel route dns gestionstock gestionstock.tontinepro.uk
sudo systemctl restart cloudflared-gestionstock
```

**L'APK de l'application des clients** n'est pas dans le depot. A chaque version, le deposer sous
ce nom exact ; tant qu'il n'y est pas, le bouton du site dit de la demander au magasin :

```bash
scp mobile/build/app/outputs/flutter-apk/app-release.apk \
    jumpy@192.168.1.100:apps/gestionstock/telechargements/gestionstock-fidelite.apk
```

`ADRESSE_PUBLIQUE` figure dans le courriel d'acces envoye au gerant a l'inscription de son
commerce : sans elle, il recoit un identifiant et un mot de passe sans savoir ou les presenter.

**Ce qu'il reste a decider avant d'accepter un client qui paie**, et qui n'est pas resolu ici :

La **disponibilite**. La caisse de vos clients depend desormais de votre electricite, de votre
liaison et de cette machine. Une coupure chez vous arrete leur commerce.

Les **sauvegardes** sont faites chaque jour, recopiees sur le poste de developpement et envoyees
chiffrees sur Google Drive (ci-dessous).

### Sauvegardes

La base ne contient plus seulement les donnees du magasin, mais celles de chaque commerce inscrit.
`deploy/sauvegarder.sh` en fait une copie par jour, dans `~/apps/gestionstock/sauvegardes/` :

| Fichier | Contenu |
|---|---|
| `gestionstock-AAAAMMJJ-HHMMSS.dump` | la base, format personnalise de `pg_dump` (deja compresse) |
| `caddy-AAAAMMJJ-HHMMSS.tar.gz` | l'autorite de certification du reseau local — sa cle privee comprise |
| `journal.log` | une ligne par sauvegarde, et la raison de chaque echec |

**Chaque sauvegarde est restauree avant d'etre gardee.** Le dump est recharge dans une base jetable
du meme conteneur, et chaque table doit y retrouver exactement autant de lignes que dans la vraie.
Une sauvegarde qui ne se restaure pas est ecartee et l'echec ecrit au journal : on ne l'apprend
pas le jour ou on en a besoin.

**Elle se lance chaque heure, et ne travaille qu'une fois par jour.** Les autres reveils trouvent
la sauvegarde du jour et repartent sans rien ecrire. Une crontab a heure fixe raterait la nuit ou
la machine etait eteinte — le journal de livraison, sauvegarde a 2 h, en a trois en septembre. Ici
la sauvegarde manquee se fait au premier reveil apres le retour du courant.

Trente jours de quotidiennes ; celle du 1er de chaque mois est gardee un an. Le dossier est en
`700` et les fichiers en `600` : l'archive du Caddy permettrait de se faire passer pour le serveur
aupres de chaque appareil du magasin.

**L'installation** — dans la crontab de `jumpy`, sans `sudo` :

```bash
( crontab -l; echo '17 * * * * $HOME/apps/gestionstock/source/deploy/sauvegarder.sh >> $HOME/apps/gestionstock/sauvegardes/journal.log 2>&1' ) | crontab -
```

**Sauvegarder tout de suite**, avant une operation risquee (une migration a la main, une remise a
zero) :

```bash
~/apps/gestionstock/source/deploy/sauvegarder.sh --maintenant
```

**Restaurer.** Arreter l'API pour que personne n'ecrive pendant l'operation, recharger, relancer :

```bash
cd ~/apps/gestionstock
SAUVEGARDE=sauvegardes/gestionstock-AAAAMMJJ-HHMMSS.dump

source/deploy/sauvegarder.sh --maintenant          # l'etat actuel, au cas ou
docker stop gestionstock-app
docker exec gestionstock-postgres dropdb -U gestionstock gestionstock
docker exec gestionstock-postgres createdb -U gestionstock gestionstock
docker exec -i gestionstock-postgres pg_restore -U gestionstock -d gestionstock --no-owner --exit-on-error < "$SAUVEGARDE"
docker start gestionstock-app
```

Flyway retrouve au demarrage la version du schema enregistree dans la sauvegarde et applique les
migrations plus recentes, s'il y en a.

L'autorite du Caddy ne se restaure que si le volume a ete perdu :

```bash
docker stop gestionstock-caddy
docker run --rm -v gestionstock-caddy-data:/donnees -v "$PWD/sauvegardes:/s:ro" alpine:3 \
    sh -c 'rm -rf /donnees/* && tar xzf /s/caddy-AAAAMMJJ-HHMMSS.tar.gz -C /donnees'
docker start gestionstock-caddy
```

#### La copie hors du serveur

Une sauvegarde qui reste sur le serveur ne protege pas de la panne de son disque. Le poste Windows
de developpement va la chercher, par SSH : `deploy/copier-sauvegardes.ps1`, dans
`D:\Sauvegardes\GestionStock`. C'est lui qui tire, et non le serveur qui depose : le serveur n'a
ainsi aucun acces au poste.

- **Chaque fichier est verifie par son empreinte SHA-256**, calculee des deux cotes. Une copie
  tronquee par une coupure est recopiee au passage suivant.
- **90 jours de quotidiennes** sur le poste, contre 30 sur le serveur, et le 1er du mois garde
  sans limite. C'est la qu'on vient chercher ce qui a ete perdu depuis longtemps.
- Le dossier n'est lisible que par le compte, SYSTEM et les administrateurs, pour la meme raison
  que sur le serveur : la cle de l'autorite du Caddy.

Tache planifiee **« Sauvegardes GestionStock »**, chaque jour a 10 h et a chaque ouverture de
session, avec rattrapage si le poste etait eteint. Son **resultat de la derniere execution**, dans
le Planificateur de taches, dit tout :

| Resultat | Sens |
|---|---|
| `0` | copies a jour |
| `1` | serveur injoignable, ou une copie n'a pas pu etre faite intacte |
| `2` | copies a jour, mais la derniere sauvegarde du serveur a plus de deux jours : `sauvegarder.sh` ne tourne plus |
| `3` | copies locales a jour, mais l'envoi vers Google Drive a echoue |

Le detail est dans `D:\Sauvegardes\GestionStock\journal.log`.

#### Google Drive

Le poste et le serveur sont dans les memes murs : un incendie ou un cambriolage emporterait les
deux. Le meme script renvoie donc chaque sauvegarde sur Google Drive, dans
`GestionStock-sauvegardes`, par rclone.

**Chiffree avant de partir**, par un remote rclone de type `crypt` (`gdrive-chiffre:`, pose sur
`gdrive:`). Ces fichiers contiennent les donnees de chaque commerce inscrit et la cle privee de
l'autorite du magasin : Google ne voit que des noms et des contenus illisibles. Seules les
sauvegardes partent, par liste d'inclusion — ni le journal, ni les cles.

- **`copy` et non `sync`** : un dossier local vide par accident ferait sinon effacer les copies
  distantes, les seules restantes a ce moment-la. La purge distante est a part, et suit la regle
  locale : 90 jours de quotidiennes, le 1er du mois garde.
- **Acces limite** (`scope=drive.file`) : rclone ne voit sur le Drive que ce qu'il y a lui-meme
  depose.

**Les cles de chiffrement sont la seule facon de relire ces copies.** Elles sont dans
`%APPDATA%\rclone\rclone.conf`, sur ce poste — celui-la meme dont la perte rendrait Drive
necessaire. Elles doivent donc exister ailleurs : un gestionnaire de mots de passe, ou une feuille
imprimee rangee hors du magasin. Sans elles, les copies sur Drive ne sont que du bruit.

Relire depuis une autre machine :

```bash
rclone config create gdrive drive scope=drive      # drive, et non drive.file : ce rclone-la
                                                   # doit voir les fichiers deposes par l'autre
rclone config create gdrive-chiffre crypt remote=gdrive:GestionStock-sauvegardes \
    filename_encryption=standard directory_name_encryption=true password=<cle 1> password2=<cle 2>
rclone copy gdrive-chiffre: ./restauration
```

**L'identifiant d'application Google partage par rclone est en cours de retrait**, et cessera de
fonctionner dans le courant de 2026. Le jour ou il tombe, la tache repond `3`. Le remplacer par
un identifiant a soi (https://rclone.org/drive/#making-your-own-client-id), puis :

```powershell
rclone config update gdrive client_id=<id> client_secret=<secret> --drive-scope drive.file
rclone config reconnect gdrive:
```

Pour la recreer sur un autre poste (PowerShell, sans droits d'administrateur) :

```powershell
$action = New-ScheduledTaskAction -Execute 'powershell.exe' -Argument '-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File <depot>\deploy\copier-sauvegardes.ps1'
$session = New-ScheduledTaskTrigger -AtLogOn -User $env:USERNAME; $session.Delay = 'PT5M'
$reglages = New-ScheduledTaskSettingsSet -StartWhenAvailable -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries -ExecutionTimeLimit (New-TimeSpan -Minutes 10)
Register-ScheduledTask -TaskName 'Sauvegardes GestionStock' -Action $action -Trigger (New-ScheduledTaskTrigger -Daily -At 10:00), $session -Settings $reglages
```

Ce que fait le serveur se lit dans son journal :

```bash
ssh jumpy@<serveur> 'journalctl -u gestionstock-deploiement -n 50'
```

Pour livrer sans attendre GitHub — une panne de leur cote, un correctif qui presse :
`~/apps/gestionstock/source/deploy/deploiement-continu.sh --maintenant`. A n'employer que la : ce
drapeau deploie sans regarder les tests.

### Le front deploye

Il est servi par nginx sur le port **9093**, a cote de l'API :

```
http://<serveur>:9093
```

Le meme nginx relaie `/api` et `/gestiondestock` vers le conteneur de l'API. Le navigateur ne voit
donc qu'une seule origine, et l'application s'ouvre depuis n'importe quel appareil du reseau — un
telephone, un poste du bureau — sans qu'aucune adresse soit a declarer cote serveur.

Deux details qui se paient cher :

- **`proxy_set_header Origin "";`** Chrome envoie un en-tete `Origin` sur toute requete POST, y
  compris de meme origine. Spring n'en sait rien : son filtre CORS voit une origine, la compare a
  `CORS_ORIGINES`, ne l'y trouve pas, et repond **403**. Le navigateur echouait la ou `curl`
  passait. Effacer l'en-tete dit au backend la verite du point de vue de nginx.
- **`try_files $uri $uri/ /index.html`** Les routes d'Angular n'existent pas sur le disque :
  ouvrir directement `/factures`, ou simplement rafraichir la page dessus, donnerait un 404.

`CORS_ORIGINES` ne sert donc plus qu'au developpement, quand le front tourne sur `localhost:4200`
et parle a l'API du serveur.

Sonde : `curl http://<serveur>:9092/gestiondestock/v1/articles/all` — un **401** signifie que
l'application tourne et que la securite fait son office.

`APP_BIND` vaut `0.0.0.0` pour que l'API soit joignable depuis le LAN pendant le developpement ;
la passer a `127.0.0.1` la referme sur le serveur seul.

## Listes et recherches

Les listes existent en deux formes. `/all` rend tout d'un bloc — passable sur quelques dizaines de
lignes — et la route sans suffixe rend une tranche :

```
GET /gestiondestock/v1/articles?page=0&size=20&sort=codeArticle,asc
GET /gestiondestock/v1/clients?page=0&size=20
GET /gestiondestock/v1/fournisseur?page=0&size=20
GET /gestiondestock/v1/ventes?page=0&size=20
```

Les recherches par code, nom ou courriel ont leur propre segment (`/articles/code/{code}`,
`/fournisseur/nom/{nom}`, `/users/email/{email}`, `/ventes/code/{code}`) : elles partageaient le
motif de la recherche par identifiant, `/articles/{id}` et `/articles/{code}` etant le meme chemin
pour Spring, et n'etaient donc pas joignables.

### Filtrer

Les listes etaient paginees mais pas filtrables : `/articles?page=3` rendait la page 3 de tout le
catalogue. Un caissier qui tape « cim » pour trouver « Sac de ciment » n'avait rien, et sur un
telephone c'est la difference entre utilisable et inutilisable.

```
GET /gestiondestock/v1/articles?q=cim&idCategory=3
GET /gestiondestock/v1/clients?q=690112233
GET /gestiondestock/v1/fournisseur?q=cimenterie
```

| Liste | Ce que `q` cherche |
|---|---|
| `/articles` | code, designation — plus `idCategory` en filtre separe |
| `/clients` | nom, prenoms, courriel, numero de telephone |
| `/fournisseur` | nom, prenom, courriel, numero de telephone |

La casse et les espaces de bord ne comptent pas : le clavier d'un telephone met une majuscule au
premier mot et un espace apres chaque mot. `q` absent ou vide ne filtre rien — une seule route
sert a lister et a chercher.

Detail d'implementation qui merite d'etre su : `q` vaut la chaine vide, jamais `null`, quand il ne
filtre pas. Un parametre nul arrive en base sans type, et PostgreSQL, voyant `lower($1)`, doit
choisir entre `lower(text)` et `lower(bytea)` — il prend le second, et la requete echoue sur
« function lower(bytea) does not exist ».

## Limites connues

A savoir avant de reprendre le developpement :

- Les mouvements anterieurs a la V5 n'ont pas de motif, et aucun ne leur a ete invente.
- Les donnees anterieures au cloisonnement n'ont pas d'entreprise. Elles restent visibles des
  comptes qui n'en ont pas eux-memes, et du super-administrateur ; une reprise les rattacherait.
- Le taux applique est fige a l'emission de la facture, mais deux ventes du meme article au meme
  moment ne peuvent pas avoir deux taux : l'exception se porte sur l'article, pas sur la ligne.
- Une commande cloturee ne se rouvre pas. Si le fournisseur livre finalement, il faut saisir une
  nouvelle commande — ce qui est voulu, mais demande de la ressaisie.
- Web Push n'est pas branche : les notifications se lisent en interrogeant l'API. Le canal viendra
  avec le front.
- Rien ne rapproche les encaissements d'un relevé : le mode et la reference sont saisis, personne
  ne les confronte a ce que la banque ou l'operateur mobile a reellement recu.
- Un retour de marchandise ne se constate pas : une commande livree etant definitive, il faudra
  une operation dediee plutot qu'un retour en arriere.
- **Spring Boot 4 est disponible et n'est pas pris.** Il repose sur Spring Framework 7, deplace des
  modules et retire les API depreciees de toute la ligne 3.x : c'est une migration en soi, a mener
  une fois celle-ci eprouvee. springdoc devra alors passer en 3.x, sa ligne 2.x etant alignee sur
  Boot 3.
- Un avertissement au demarrage : `InitializeUserDetailsBeanManagerConfigurer` signale que le
  `DaoAuthenticationProvider` declare rend inutile la configuration automatique. C'est notre cas
  et c'est voulu — reste a le taire, ce qui tient en une ligne de configuration.
