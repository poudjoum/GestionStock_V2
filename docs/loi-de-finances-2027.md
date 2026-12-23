# Loi de finances 2027 : ce qui est prêt, ce qui reste à vérifier

**État au 23 décembre 2026 : en attente du texte promulgué.** Ne pas fusionner la branche
`feature/loi-finances-2027` avant d'avoir coché toute la partie « À vérifier ». Une fusion dans `master` se
déploie seule entre 22 h et 6 h.

Les chiffres viennent du projet de loi déposé au Parlement :

- [projet de loi, version anglaise](https://www.dgb.cm/wp-content/uploads/2026/12/Projet-de-Loi-de-Finances-2027-PRC-Final-version-Anglaise_OK.pdf) ;
- [exposé des motifs, en français](https://plateformeparlementaire.cm/assets/budgeteque/projetDeLoiDeFinance/2027/expMotif_fr.pdf).

La version anglaise numérote autrement : « 470 b » est notre article 470 ter, « M 7 c » notre article L 7 quater.

## 1. À vérifier sur le texte promulgué

Pour chaque ligne : lire l'article, comparer, cocher. Si un chiffre diffère, corriger le code **et** le test.

| Vu | Article | Règle en 2026 | Règle codée pour 2027 | Où dans le code |
|---|---|---|---|---|
| ☐ | C 40 | Impôt unique (IGS), 10 classes | 12 classes, tableau ci-dessous | `CalculFiscal.IGS_2027` |
| ☐ | 105 (1) | Premier emploi : moins de 35 ans | Femmes : moins de 40 ans | `Employe.ageLimitePremierEmploi` |
| ☐ | 105 (3) | Dispense pendant 3 ans | Femmes : 5 ans | `Employe.dispensePremierEmploi` |
| ☐ | 143 (5) | Frais de banque : facture électronique | L'avis de débit suffit, avec le NIU de la banque | `CalculFiscal.refusDeduction` |
| ☐ | Entrée en vigueur | | 1er janvier 2027 | `CalculFiscal.LOI_2027`, `Employe.femmeDes2027` |

**Barème de l'impôt unique, article C 40**

| Vu | Ventes de l'année, hors taxe | 2026 | 2027 |
|---|---|---|---|
| ☐ | Moins de 500 000 F | 20 000 | 20 000 |
| ☐ | De 500 000 F à moins de 1 million | 30 000 | 30 000 |
| ☐ | De 1 à moins de 1,5 million | 40 000 | 40 000 |
| ☐ | De 1,5 à moins de 2 millions | 50 000 | 50 000 |
| ☐ | De 2 à moins de 2,5 millions | 60 000 | 60 000 |
| ☐ | De 2,5 à moins de 5 millions | 150 000 | **100 000** |
| ☐ | De 5 à moins de 7,5 millions | 300 000 | **240 000** |
| ☐ | De 7,5 à moins de 10 millions | 300 000 | 300 000 |
| ☐ | De 10 à moins de 15 millions | 500 000 | **400 000** |
| ☐ | De 15 à moins de 20 millions | 500 000 | **600 000** |
| ☐ | De 20 à moins de 30 millions | 1 000 000 | **800 000** |
| ☐ | De 30 à moins de 50 millions | 2 000 000 | **1 200 000** |

**Ce que le projet ne touche pas.** À confirmer aussi, car le Parlement a pu l'amender :

- ☐ limite de l'impôt unique : 50 millions, 30 millions pour une profession libérale ;
- ☐ moitié prix pour les membres d'un centre de gestion agréé ;
- ☐ TVA à 19,25 % et acompte du réel à 2,2 % ;
- ☐ pas de TVA récupérée sur un paiement en espèces à partir de 100 000 F ;
- ☐ impôt sur le salaire, crédit foncier, Fonds national de l'emploi, redevance audiovisuelle : aucun nouveau
  barème de paie à saisir.

## 2. À décider ensemble

**a. Les arrondis (article L 7 quater, nouveau). Pas encore codé.**
Le projet arrondit toutes les bases d'impôt au millier de francs inférieur, et les montants à payer au franc
inférieur. GestionStock arrondit au franc le plus proche. Exemple, l'acompte sur 7 296 500 F de ventes :

| | Base | Acompte de 2 % | Part de la commune | Total |
|---|---|---|---|---|
| Aujourd'hui | 7 296 500 | 145 930 | 14 593 | 160 523 |
| Avec la règle | 7 296 000 | 145 920 | 14 592 | 160 512 |

L'écart ne dépasse pas une vingtaine de francs par acompte. Il faut décider si la règle vaut aussi, sur les
bulletins, pour l'impôt sur le salaire et la redevance. Le crédit foncier et le FNE prennent déjà le millier
inférieur. La CNPS n'est pas un impôt : sa règle ne change pas sans autre texte.

**b. L'impôt unique payé en 2027 sur les ventes de 2026.**
Codé : barème 2026, car l'année des ventes décide. À confirmer par un fiscaliste ou le centre des impôts.

**c. Une femme embauchée avant 2027 a-t-elle droit aux 5 ans ?**
Codé : non, elle garde 3 ans. Le projet ne dit rien des contrats en cours. Le choix est prudent : il évite de
dispenser un commerce de charges qu'il devrait.

**d. La retenue de 2 % sur les factures des commerces à l'impôt unique (article C 38). Pas calculée.**
Certains clients garderont 2 % de la facture, à déduire de l'impôt unique. Le guide demande de les ôter à la
main. Faut-il un écran pour noter ces retenues ?

**e. Le timbre de 1 % sur les espèces (article 470 ter). Pas calculé.**
Il touche tout paiement en espèces de 100 000 F ou plus, toutes taxes comprises, en additionnant les versements
d'une même vente. Le client le paie. Le commerce l'encaisse, l'écrit à part sur le reçu et le verse avant le 15
du mois suivant. S'il l'oublie, il le doit lui-même, avec une amende de 10 % de la somme encaissée. Il doit
aussi proposer un moyen de paiement sans espèces. C'est le changement le plus visible à la caisse : faut-il
l'ajouter au ticket et aux déclarations ?

## 3. Le jour où la loi est promulguée

1. ☐ Récupérer le texte signé (prc.cm, impots.cm ou Journal officiel). Noter ici son numéro et sa date.
2. ☐ Cocher la partie 1, trancher la partie 2, corriger le code et les tests.
3. ☐ Retirer les mentions « projet de loi » et « 23 décembre 2026 » :
   `docs/guide-impots-et-bilans.md`, `docs/guide-personnel-et-paie.md`, les commentaires de `CalculFiscal` et
   d'`Employe`.
4. ☐ Remettre la branche à jour avec `master`, puis relancer tous les tests, serveur et interface.
5. ☐ Fusionner, avec l'accord du propriétaire, puis vérifier le déploiement.
6. ☐ Mettre à jour jumpy-tech.uk (hors de ce dépôt) : « Code général des impôts, édition 2026 » devient
   « Code général des impôts, à jour de la loi de finances 2027 ».

Si la fusion tarde après le 1er janvier, l'application en ligne estime l'impôt unique de 2027 avec le barème de
2026. L'estimation se corrige seule après la mise à jour. Ne pas noter de déclaration 2027 comme faite avant :
ses montants seraient figés.

## 4. Tests

Au 23 décembre 2026, les 792 tests du serveur passent sur le commit `fa9dafe`. Ils contrôlent les bornes de
chaque classe pour 2026 et 2027. Ceux de l'interface n'ont pas été relancés : seuls deux textes d'aide y ont
changé.

| Test | Ce qu'il contrôle |
|---|---|
| `CalculFiscalTest` | Les deux barèmes, l'avis de débit des banques |
| `PremierEmploiTest` | L'âge et la durée, selon le sexe et la date de signature |
| `ImpotsEtBilansTest`, `RhEtPaieTest` | Les mêmes règles à travers l'application |
