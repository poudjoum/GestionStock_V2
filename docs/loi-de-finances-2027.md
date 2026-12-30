# Loi de finances 2027 : ce qui est prêt, ce qui reste à faire

**État au 30 décembre 2026 : la loi est signée, le code est conforme, mise en ligne
acceptée par le propriétaire.** Une fusion dans `master` se déploie seule entre 22 h et 6 h.

Le texte est la **loi n° 2026/006 du 24 décembre 2026** :
[texte signé, en français, sur le site de la Présidence](https://www.prc.cm/fr/multimedia/documents/10896-loi-n-2026-006-du-24-dec-2026-loi-de-finances-2027).

## 1. Vérifié sur le texte signé

Chaque ligne a été comparée au texte signé le 30 décembre 2026 : aucun chiffre à corriger.

| Vu | Article | Règle en 2026 | Règle codée pour 2027 | Où dans le code |
|---|---|---|---|---|
| ☑ | C 40 | Impôt unique (IGS), 10 classes | 12 classes, tableau ci-dessous | `CalculFiscal.IGS_2027` |
| ☑ | 105 (1) | Premier emploi : moins de 35 ans | Femmes : moins de 40 ans | `Employe.ageLimitePremierEmploi` |
| ☑ | 105 (3) | Dispense pendant 3 ans | Femmes : 5 ans | `Employe.dispensePremierEmploi` |
| ☑ | 143 (5) | Frais de banque : facture électronique | L'avis de débit suffit, avec le NIU de la banque | `CalculFiscal.refusDeduction` |
| ☑ | 470 ter | Pas de timbre sur les espèces | 1 % à partir de 100 000 F, versements additionnés | `CalculFiscal.timbre`, `FactureServiceImpl.timbreDe` |
| ☑ | L 7 quater | Au franc le plus proche | Bases au millier inférieur, impôt au franc inférieur | `CalculFiscal.base`, `CalculFiscal.impot`, `CalculPaie` |
| ⚠ | Entrée en vigueur | | 1er janvier 2027 : la loi vaut pour l'exercice 2027, mais nous n'y avons pas trouvé d'article qui fixe le jour | `CalculFiscal.LOI_2027`, `Employe.femmeDes2027` |

**Barème de l'impôt unique, article C 40**

| Vu | Ventes de l'année, hors taxe | 2026 | 2027 |
|---|---|---|---|
| ☑ | Moins de 500 000 F | 20 000 | 20 000 |
| ☑ | De 500 000 F à moins de 1 million | 30 000 | 30 000 |
| ☑ | De 1 à moins de 1,5 million | 40 000 | 40 000 |
| ☑ | De 1,5 à moins de 2 millions | 50 000 | 50 000 |
| ☑ | De 2 à moins de 2,5 millions | 60 000 | 60 000 |
| ☑ | De 2,5 à moins de 5 millions | 150 000 | **100 000** |
| ☑ | De 5 à moins de 7,5 millions | 300 000 | **240 000** |
| ☑ | De 7,5 à moins de 10 millions | 300 000 | 300 000 |
| ☑ | De 10 à moins de 15 millions | 500 000 | **400 000** |
| ☑ | De 15 à moins de 20 millions | 500 000 | **600 000** |
| ☑ | De 20 à moins de 30 millions | 1 000 000 | **800 000** |
| ☑ | De 30 à moins de 50 millions | 2 000 000 | **1 200 000** |

**Ce que la loi ne change pas** (aucun article ne le modifie dans le texte signé) :

- ☑ limite de l'impôt unique : 50 millions, 30 millions pour une profession libérale ;
- ☑ moitié prix pour les membres d'un centre de gestion agréé ;
- ☑ TVA à 19,25 % et acompte du réel à 2,2 % ;
- ☑ pas de TVA récupérée sur un paiement en espèces à partir de 100 000 F ;
- ☑ impôt sur le salaire, crédit foncier, Fonds national de l'emploi, redevance audiovisuelle : aucun nouveau
  barème de paie à saisir.

## 2. Les choix faits, et ce qui reste à confirmer

**a. Les arrondis (article L 7 quater). Codé.**
La loi arrondit les bases au millier de francs inférieur, et les montants à payer au franc inférieur, « sans
exception d'impôt ». Exemple, l'acompte sur 7 296 500 F de ventes :

| | Base | Acompte de 2 % | Part de la commune | Total |
|---|---|---|---|---|
| Ventes de 2026 | 7 296 500 | 145 930 | 14 593 | 160 523 |
| Ventes de 2027 | 7 296 000 | 145 920 | 14 592 | 160 512 |

L'année du mois déclaré décide : décembre 2026, déclaré en janvier 2027, garde l'ancien calcul. La règle vaut
aussi pour l'impôt sur les salaires. Les centimes additionnels se calculent sur l'impôt exact, et seul leur
résultat est arrondi. La CNPS n'est pas un impôt : elle ne change pas. **À confirmer par un fiscaliste.**

**b. L'impôt unique payé en 2027 sur les ventes de 2026.**
Codé : barème 2026, car l'année des ventes décide. À confirmer par un fiscaliste ou le centre des impôts.

**c. Une femme embauchée avant 2027 a-t-elle droit aux 5 ans ?**
Codé : non, elle garde 3 ans. La loi ne dit rien des contrats en cours. Le choix est prudent : il évite de
dispenser un commerce de charges qu'il devrait.

**d. La retenue de 2 % sur les factures des commerces à l'impôt unique (article C 38). Pas calculée.**
Certains clients garderont 2 % de la facture, à déduire de l'impôt unique. Le guide demande de les ôter à la
main. Faut-il un écran pour noter ces retenues ?

**e. Le timbre de 1 % sur les espèces (article 470 ter). Codé.**

- Le serveur calcule le timbre. L'interface refait le même calcul pour annoncer le montant, même hors ligne.
- Il est gardé à part du règlement (`reglement.timbre`, migration `V52`) : il ne solde jamais la facture et
  n'entre pas dans les ventes.
- Quand les espèces d'une même facture atteignent 100 000 F, le timbre rattrape les versements d'avant. Si un
  paiement est annulé, le timbre en trop est retiré.
- Il compte dans le tiroir, la recette et le solde du compte de caisse. Il est à part dans la comptabilité et
  l'Excel du comptable.
- Une déclaration « Timbre » paraît chaque mois où il y en a eu, à payer avant le 15 du mois suivant.
- Limite connue : deux factures pour une même vente ne sont pas additionnées.

## 3. Ce qui reste à faire

1. ☑ Récupérer le texte signé.
2. ☑ Comparer la partie 1, ajouter les arrondis et le timbre, avec leurs tests.
3. ☑ Retirer les mentions « projet de loi » des guides et du code.
4. ☑ Validation par le propriétaire (30 décembre 2026).
5. ☑ Remettre la branche à jour avec `master`, puis relancer tous les tests, serveur et interface.
6. ☐ Fusionner (accord donné le 30 décembre 2026), puis vérifier le déploiement.
7. ☐ Mettre à jour jumpy-tech.uk (hors de ce dépôt) : « Code général des impôts, édition 2026 » devient
   « Code général des impôts, à jour de la loi de finances 2027 ».
8. ☐ Dans un second temps : la retenue de 2 % (point d).

Si la fusion tarde après le 1er janvier, l'application en ligne ne demande pas le timbre, alors que le commerce le
doit. Elle estime aussi l'impôt unique de 2027 avec le barème de 2026. L'estimation se corrige seule après la
mise à jour, mais pas le timbre des ventes déjà encaissées. Ne pas noter de déclaration 2027 comme faite avant :
ses montants seraient figés.

## 4. Tests

Au 30 décembre 2026, les 808 tests du serveur et les 82 tests de l'interface passent. Le parcours a aussi été
joué à l'écran sur une copie locale datée du 7 janvier 2027, avec un commerce inventé.

| Test | Ce qu'il contrôle |
|---|---|
| `CalculFiscalTest` | Les deux barèmes, l'avis de débit des banques, les arrondis, le calcul du timbre |
| `CalculPaieTest` | Les arrondis de la paie, avant et après le 1er janvier 2027 |
| `TimbreEtArrondisTest` | Le timbre à travers l'application : seuil, paiement en plusieurs fois, annulation, déclaration |
| `timbre.spec.ts` | Le même calcul côté interface |
| `PremierEmploiTest` | L'âge et la durée, selon le sexe et la date de signature |
| `ImpotsEtBilansTest`, `RhEtPaieTest` | Les mêmes règles à travers l'application |
