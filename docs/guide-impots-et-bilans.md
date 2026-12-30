# Suivre ses impôts et son bilan avec GestionStock

Ce guide s'adresse au commerçant et au comptable. Il montre comment savoir ce que le commerce gagne
vraiment, ce qu'il doit déclarer, et avant quelle date.

Les commerces et les montants visibles sur les images sont inventés.

**Sommaire**

1. [Avant de commencer](#avant-de-commencer)
2. [Choisir son régime d'impôt](#choisir-son-régime-dimpôt)
3. [Noter ses dépenses](#noter-ses-dépenses)
4. [Savoir quoi déclarer, et quand](#savoir-quoi-déclarer-et-quand)
5. [Encaisser 100 000 F ou plus en espèces : le timbre](#encaisser-100-000-f-ou-plus-en-espèces--le-timbre)
6. [Si vous payez l'impôt unique (IGS)](#si-vous-payez-limpôt-unique-igs)
7. [Lire son bilan](#lire-son-bilan)
8. [Préparer le dossier du comptable](#préparer-le-dossier-du-comptable)
9. [Ce que GestionStock ne fait pas](#ce-que-gestionstock-ne-fait-pas)
10. [Les mots difficiles](#les-mots-difficiles)
11. [Pour l'éditeur de GestionStock](#pour-léditeur-de-gestionstock)

## Avant de commencer

Les impôts et les bilans sont une option. Si le menu **Impôts et bilans** n'apparaît pas chez vous,
demandez à l'éditeur de GestionStock de l'ouvrir pour votre commerce.

L'administrateur et le comptable voient ces écrans. Le gérant et le caissier ne les voient pas, car on
y lit le total des salaires.

> **Loi de finances 2027.** Les règles « à partir de 2027 » de ce guide viennent du texte signé : la
> loi n° 2026/006 du 24 décembre 2026. En cas de doute, demandez à votre comptable ou à votre centre des impôts.

Trois habitudes rendent les chiffres justes :

- **Enregistrez toutes vos ventes**, et émettez leur facture si vous facturez la TVA.
- **Enregistrez vos achats** dans « Commandes », pour que le prix d'achat des articles soit connu.
- **Notez vos dépenses** au fur et à mesure. Sans elles, le bénéfice paraît plus gros qu'il ne l'est.
  Les factures notées dans « Factures fournisseurs » y vont toutes seules : voir le
  [guide des comptes et des fournisseurs](guide-comptes-et-fournisseurs.md).

## Choisir son régime d'impôt

Ouvrez **Impôts et bilans → Déclarations**, puis **Choisir mon régime**.

![L'écran où l'on choisit entre l'impôt unique et le régime du réel](images/impots-et-bilans/02-choisir-son-regime.png)

*Votre régime est écrit sur votre attestation de conformité fiscale. En cas de doute, demandez à votre
comptable ou à votre centre des impôts.*

| | Impôt unique (IGS) | Régime du réel |
|---|---|---|
| Pour qui | Moins de 50 millions de ventes par an (30 millions pour une profession libérale) | À partir de cette limite |
| Ce que vous payez | Un seul montant par an, selon vos ventes | Chaque mois, la TVA et un acompte de 2,2 % des ventes |
| Quand | Avant le 15 avril, ou en quatre fois | Avant le 15 du mois suivant |
| TVA sur vos factures | Non | Oui |

Indiquez ensuite **le premier mois à suivre**. GestionStock calcule vos déclarations à partir de ce
mois-là. Pour les mois d'avant, il demande seulement combien vous avez vendu. Si vos ventes étaient
déjà enregistrées ici, le montant est rempli pour vous.

## Noter ses dépenses

Ouvrez **Impôts et bilans → Dépenses**, puis **Noter une dépense**.

![La saisie d'une dépense](images/impots-et-bilans/04-noter-une-depense.png)

*La partie « TVA de cette facture » n'apparaît qu'au régime du réel.*

**Ne notez pas ici** :

- ce qui est déjà sorti de la caisse, et noté dans « Ma caisse » ;
- la TVA, les acomptes d'impôt et l'impôt unique que vous versez ;
- les salaires, si vous faites la paie dans GestionStock.

Tout cela est déjà compté. Le noter deux fois ferait baisser votre bénéfice pour rien.

![La liste des dépenses du mois](images/impots-et-bilans/03-depenses.png)

*La réparation du groupe électrogène a été payée en espèces, pour plus de 100 000 F : sa TVA est perdue.*

**Pour récupérer la TVA d'une facture**, au régime du réel, il faut :

1. une facture électronique des impôts ;
2. le NIU (numéro d'impôt) de votre fournisseur ;
3. un paiement autrement qu'en espèces, à partir de 100 000 F.

La TVA des restaurants, des hôtels et des réceptions ne se récupère pas.

**À partir de 2027, pour les frais de banque**, l'avis de débit remplace la facture électronique. Il doit
porter le NIU de la banque et le vôtre. Notez la dépense dans « Frais de banque », avec le NIU de la banque.

Deux dépenses ne font pas baisser le bénéfice du mois : les **marchandises**, qui comptent le jour où
vous les vendez, et le **matériel**, qui sert plusieurs années.

## Savoir quoi déclarer, et quand

Ouvrez **Impôts et bilans → Déclarations**. Le plus urgent est en haut.

![La liste des déclarations à faire, avec leur montant et leur date limite](images/impots-et-bilans/05-declarations.png)

*Touchez « Voir le calcul » pour comprendre un montant. Ici : la TVA facturée aux clients, moins la TVA
payée aux fournisseurs.*

GestionStock n'envoie rien et ne paie rien. Voici comment faire :

1. Lisez le montant à l'écran.
2. Déclarez et payez comme d'habitude, auprès des impôts ou de la CNPS.
3. Revenez ici et touchez **C'est fait**. Notez la date et le numéro de votre quittance.

![La date et le numéro de quittance, à remplir après avoir payé](images/impots-et-bilans/06-noter-declaree-faite.png)

*Une fois la déclaration notée, ses montants ne changent plus. Si vous vous êtes trompé,
l'administrateur touche « Je me suis trompé ».*

Trois cas à connaître :

- **Vous avez payé plus de TVA que vous n'en avez facturé.** Il n'y a rien à payer ; la différence passe
  au mois suivant. C'est le crédit de TVA.
- **Une facture oubliée revient après la déclaration.** Notez-la normalement : sa TVA compte le mois
  suivant.
- **« Le calcul donnerait maintenant… »** Une vente ou une dépense a changé après votre déclaration.
  Parlez-en à votre comptable.

**À partir de 2027, les calculs s'arrondissent vers le bas.** Les ventes et la TVA se comptent sur le millier de
francs inférieur, et l'impôt s'arrête au franc inférieur. Exemple : pour 7 296 500 F de ventes, l'acompte se
calcule sur 7 296 000 F, soit 160 512 F. Les mois de 2026 gardent l'ancien calcul. Un écart de quelques francs
avec vos factures est donc normal.

## Encaisser 100 000 F ou plus en espèces : le timbre

À partir du 1er janvier 2027, un client qui paie **100 000 F ou plus en espèces** paie **1 % de plus**. C'est le
timbre. Il concerne tous les commerces, à l'impôt unique comme au réel. Cet argent n'est pas à vous : vous le
gardez pour l'État.

GestionStock le calcule tout seul. À la caisse, le montant à demander le comprend déjà.

![La caisse demande 277 015 F : 274 275 F d'achats et 2 740 F de timbre](images/impots-et-bilans/12-timbre-a-la-caisse.png)

*Demandez le grand chiffre du haut. La monnaie à rendre tient compte du timbre.*

**Le client veut l'éviter ?** Il paie par Mobile Money, virement ou chèque : le timbre disparaît. La loi vous
oblige d'ailleurs à accepter au moins un moyen de paiement autre que les espèces.

![Le ticket, avec le timbre sur sa propre ligne](images/impots-et-bilans/13-timbre-sur-le-ticket.png)

*Le timbre est écrit à part, sous le total, comme la loi le demande.*

**Le client paie en plusieurs fois ?** Les versements en espèces d'une même facture s'additionnent. Dès qu'ils
atteignent 100 000 F, le timbre est dû sur l'ensemble.

![Une facture de 248 040 F payée en deux fois](images/impots-et-bilans/14-timbre-en-deux-fois.png)

*Ce client a déjà versé 60 000 F, sans timbre. Il apporte les 188 040 F restants : le timbre porte sur les
248 040 F, soit 2 480 F. L'écran indique la somme exacte à recevoir.*

**Reversez-le avant le 15 du mois suivant.** Le total du mois vous attend dans **Déclarations**.

![Le timbre du mois, parmi les déclarations à faire](images/impots-et-bilans/15-timbre-a-declarer.png)

*S'il n'y a eu aucun paiement en espèces de 100 000 F ou plus, cette ligne n'apparaît pas.*

À savoir :

- **Le timbre n'est ni une vente, ni une dépense.** Il ne change pas votre bénéfice. Il est bien compté dans le
  tiroir de la caisse, puisque vous l'avez reçu.
- **Si vous oubliez de le demander**, vous le devez vous-même, avec une amende de 10 % de la somme encaissée.
- **Vous annulez un paiement ?** GestionStock retire le timbre qui n'est plus dû.
- **La facture date de 2026, mais le client paie en 2027 ?** C'est la date du paiement qui compte.

## Si vous payez l'impôt unique (IGS)

Vous n'avez ni TVA ni acompte à déclarer, seulement le timbre s'il y en a un. L'écran montre l'impôt de l'année et la limite à ne pas
dépasser.

![Une épicerie à l'impôt unique, proche de la limite de 50 millions](images/impots-et-bilans/07-impot-unique.png)

*Cette épicerie a vendu pour 46 millions. GestionStock la prévient qu'elle approche de la limite.*

| Ventes de l'année, hors taxe | Ventes de 2026 | Ventes de 2027 |
|---|---|---|
| Moins de 500 000 F | 20 000 F | 20 000 F |
| De 500 000 F à moins de 1 million | 30 000 F | 30 000 F |
| De 1 à moins de 1,5 million | 40 000 F | 40 000 F |
| De 1,5 à moins de 2 millions | 50 000 F | 50 000 F |
| De 2 à moins de 2,5 millions | 60 000 F | 60 000 F |
| De 2,5 à moins de 5 millions | 150 000 F | 100 000 F |
| De 5 à moins de 7,5 millions | 300 000 F | 240 000 F |
| De 7,5 à moins de 10 millions | 300 000 F | 300 000 F |
| De 10 à moins de 15 millions | 500 000 F | 400 000 F |
| De 15 à moins de 20 millions | 500 000 F | 600 000 F |
| De 20 à moins de 30 millions | 1 000 000 F | 800 000 F |
| De 30 à moins de 50 millions | 2 000 000 F | 1 200 000 F |

GestionStock choisit la colonne d'après l'année des ventes. L'impôt sur vos ventes de 2026, payé en 2027,
suit donc la colonne 2026.

Les membres d'un centre de gestion agréé paient la moitié.

**Ce qui change aussi à partir de 2027 :**

- L'impôt unique remplace la taxe de développement local de votre commerce. Celle de vos employés reste
  retenue sur leur salaire.
- Certains clients, chargés par la loi de retenir l'impôt, gardent 2 % de vos factures. Ce n'est pas perdu :
  cette somme se déduit de votre impôt unique. Demandez-leur l'attestation. **GestionStock ne connaît pas ces
  retenues : ôtez-les vous-même du montant affiché.**

**Si vous payez en quatre fois**, GestionStock estime chaque trimestre d'après vos ventes depuis janvier.
Le quatrième trimestre fait le compte juste. La loi ne dit pas comment couper l'impôt en quatre :
vérifiez le montant avec votre centre des impôts.

**À partir de 10 millions de ventes**, vous devez aussi une déclaration annuelle détaillée, avant le
15 mai.

## Lire son bilan

Ouvrez **Impôts et bilans → Bilan**. Choisissez le mois, le trimestre ou l'année. Les flèches passent
à la période d'avant ou d'après.

![Le bilan du mois de novembre](images/impots-et-bilans/08-bilan-du-mois.png)

*Lisez de haut en bas : les ventes, moins le prix d'achat des marchandises, moins les dépenses et les
salaires. Il reste le bénéfice.*

- **La marge** est ce que vous gagnez sur vos ventes, avant de payer vos frais.
- **Le bénéfice estimé avant impôt** est ce qui reste une fois les frais payés. S'il est négatif, le
  commerce a perdu de l'argent.

Sur un trimestre ou une année, chaque mois a sa colonne. On voit tout de suite quel mois a pesé.

![Le bilan du trimestre, avec une colonne par mois](images/impots-et-bilans/09-bilan-du-trimestre.png)

*Le bandeau orange prévient quand il manque quelque chose. Ici, la paie de décembre n'est pas validée.*

Les mêmes écrans s'ouvrent sur un téléphone.

![Le bilan sur un téléphone](images/impots-et-bilans/11-telephone-bilan.png)

## Préparer le dossier du comptable

Sur l'écran **Bilan**, choisissez **Année**, puis touchez **Excel pour le comptable**. Le fichier contient :

- le bilan, mois par mois ;
- toutes les dépenses, avec leur TVA ;
- les déclarations, faites ou à faire, avec leur calcul ;
- une page « À lire », qui dit ce qui manque.

Votre comptable s'en sert pour préparer la déclaration annuelle, appelée DSF. Dates limites :

| Votre situation | Avant le |
|---|---|
| Impôt unique, à partir de 10 millions de ventes | 15 mai |
| Régime du réel, entreprise à votre nom | 15 mars |
| Société suivie par un centre local | 15 mai |
| Société suivie par les moyennes entreprises ou un centre spécialisé | 15 avril |
| Société suivie par les grandes entreprises | 15 mars |

## Ce que GestionStock ne fait pas

- Il n'envoie aucune déclaration et ne paie rien. Il n'est pas relié aux services des impôts.
- Ses factures ne sont pas les factures électroniques certifiées par l'administration.
- Il ne remplace pas le bilan officiel (OHADA) : il ne connaît ni vos emprunts, ni l'usure du matériel,
  ni la valeur de votre stock au début et à la fin de l'année.
- Il ne calcule pas l'impôt final sur le bénéfice. Il montre seulement les acomptes de 2,2 % ; votre
  comptable calcule le solde.
- Il additionne les espèces facture par facture. Si vous coupez une même vente en deux factures, il ne le voit
  pas : le timbre reste pourtant dû.
- Il ne connaît pas les cas particuliers : ventes à l'État, retenues faites par vos clients, produits à
  marge fixée par l'État, exportations, loyers, taxes de la commune.

Les règles viennent du Code général des impôts, édition 2026, et de la loi de finances 2027 (loi n° 2026/006 du 24 décembre 2026)
pour ce qui commence en 2027. Faites relire votre première déclaration par un comptable.

## Les mots difficiles

| Mot | Ce qu'il veut dire |
|---|---|
| **Acompte** | Une avance sur l'impôt de l'année, payée chaque mois |
| **CNPS** | Caisse nationale de prévoyance sociale : retraite, famille, accidents du travail |
| **Crédit de TVA** | La TVA payée en trop, à déduire le mois suivant |
| **DSF** | Déclaration statistique et fiscale : le dossier annuel remis aux impôts |
| **Hors taxe** | Le prix sans la TVA |
| **IGS** | Impôt général synthétique : l'impôt unique des petits commerces |
| **NIU** | Numéro d'identifiant unique : le numéro d'impôt d'une personne ou d'une entreprise |
| **Quittance** | Le reçu qui prouve que vous avez payé |
| **Timbre** | La taxe de 1 % sur un paiement en espèces de 100 000 F ou plus, à partir de 2027 |
| **TVA** | Taxe sur la valeur ajoutée : 19,25 % du prix, que vous encaissez pour l'État |

## Pour l'éditeur de GestionStock

L'option s'ouvre commerce par commerce, sur l'écran **Commerces**, avec l'icône en forme de temple. Elle
ne dépend pas de l'option « RH et paie ». Si vous la fermez, les dépenses et les déclarations sont
gardées.

![L'icône qui ouvre l'option pour un commerce](images/impots-et-bilans/01-option-par-commerce.png)

*L'icône verte indique une option ouverte.*
