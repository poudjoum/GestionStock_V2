package com.jumpy.tech.gestionstock.gestiondestock.paie;

import com.jumpy.tech.gestionstock.gestiondestock.exception.ErrorCodes;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.CalculFiscal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Les taux et les grilles de la paie camerounaise. Tout ce qu'une loi peut changer est ici, et rien
 * de ce qui est ici n'est ecrit ailleurs. Les taux sont en pour cent, les montants en francs.
 *
 * Sources du bareme par defaut, relevees le 22/12/2026 :
 * - CNPS : decret 2016/072 du 15 fevrier 2016 (texte lu).
 * - Heures supplementaires : decret 95/677/PM, article 12. Part saisissable : decret 94/197/PM, article 2.
 * - Impots : Code general des impots, edition officielle 2026 (texte lu). IRPP, articles 29, 34, 69, 71
 *   et 81 ; avantages en nature, article 33 ; taxe de developpement local, article C 86 ; credit
 *   foncier et FNE, loi 90/050, article 6 ; redevance audiovisuelle, ordonnance 89/004, article 3.
 */
public record Bareme(
        /** Sous ce brut taxable mensuel : ni IRPP, ni CAC, ni credit foncier du salarie. */
        BigDecimal seuilImposition,
        BigDecimal fraisProfessionnels,
        /** Par an : au-dela, les frais professionnels ne montent plus. */
        BigDecimal plafondFraisProfessionnels,
        BigDecimal deductionAnnuelle,
        /** Par an ; la valeur est un taux, applique a la part du revenu dans la tranche. */
        List<Palier> irpp,
        BigDecimal cac,
        BigDecimal cfcSalarie,
        BigDecimal cfcEmployeur,
        BigDecimal fne,
        BigDecimal pensionSalarie,
        BigDecimal pensionEmployeur,
        BigDecimal plafondCnps,
        BigDecimal familleGeneral,
        BigDecimal familleAgricole,
        BigDecimal familleEnseignement,
        BigDecimal risqueA,
        BigDecimal risqueB,
        BigDecimal risqueC,
        /** Redevance audiovisuelle : un montant par mois, selon le brut taxable. */
        List<Palier> redevance,
        /** Taxe de developpement local : un montant par an, selon le salaire de base mensuel. */
        List<Palier> developpementLocal,
        BigDecimal avantageLogement,
        BigDecimal avantageElectricite,
        BigDecimal avantageEau,
        BigDecimal avantageDomestique,
        BigDecimal avantageVehicule,
        BigDecimal avantageNourriture,
        BigDecimal avantageTelephone,
        BigDecimal avantageCarburant,
        BigDecimal avantageGardiennage,
        BigDecimal avantageInternet,
        BigDecimal hsJour1,
        BigDecimal hsJour2,
        BigDecimal hsJour3,
        BigDecimal hsDimanche,
        BigDecimal hsNuit,
        int ancienneteAPartirDe,
        BigDecimal anciennetePremierTaux,
        BigDecimal ancienneteParAnnee,
        /** Part saisissable du salaire mensuel : un taux par fraction. */
        List<Palier> partSaisissable,
        BigDecimal smig) {

    /** Jusqu'a tel montant compris, telle valeur. La derniere ligne d'une grille n'a pas de borne. */
    public record Palier(BigDecimal jusqua, BigDecimal valeur) {
    }

    private static final BigDecimal CENT = BigDecimal.valueOf(100);

    public static Bareme parDefaut() {
        return new Bareme(n("62000"), n("30"), n("4800000"), n("500000"),
                grille("2000000:10", "3000000:15", "5000000:25", ":35"),
                n("10"), n("1"), n("1.5"), n("1"),
                n("4.2"), n("4.2"), n("750000"), n("7"), n("5.65"), n("3.7"), n("1.75"), n("2.5"), n("5"),
                grille("50000:0", "100000:750", "200000:1950", "300000:3250", "400000:4550", "500000:5850",
                        "600000:7150", "700000:8450", "800000:9750", "900000:11050", "1000000:12350", ":13000"),
                grille("61999:0", "75000:3000", "100000:6000", "125000:9000", "150000:12000", "200000:15000",
                        "250000:18000", "300000:24000", "500000:27000", ":30000"),
                n("15"), n("4"), n("2"), n("5"), n("10"), n("10"), n("5"), n("10"), n("5"), n("5"),
                n("20"), n("30"), n("40"), n("40"), n("50"),
                2, n("4"), n("2"),
                grille("18750:10", "37500:20", "75000:25", "112500:33.3333", "142500:50", ":100"),
                n("60000"));
    }

    // --- Ce que le bareme calcule -------------------------------------------------------------

    /** Le montant de la ligne ou tombe ce salaire. */
    static BigDecimal montant(List<Palier> grille, BigDecimal salaire) {
        return grille.stream().filter(p -> p.jusqua() == null || salaire.compareTo(p.jusqua()) <= 0)
                .findFirst().map(Palier::valeur).orElse(BigDecimal.ZERO);
    }

    /** La somme des parts, chaque tranche a son taux. */
    static BigDecimal progressif(List<Palier> grille, BigDecimal revenu) {
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal bas = BigDecimal.ZERO;
        for (Palier p : grille) {
            BigDecimal haut = p.jusqua() == null ? revenu : revenu.min(p.jusqua());
            if (haut.compareTo(bas) > 0) {
                total = total.add(haut.subtract(bas).multiply(p.valeur()));
            }
            if (p.jusqua() == null || revenu.compareTo(p.jusqua()) <= 0) {
                break;
            }
            bas = p.jusqua();
        }
        return total.divide(CENT, 6, RoundingMode.HALF_UP);
    }

    /** L'impot du mois : le revenu annuel qu'il laisse supposer, impose, puis divise par douze. */
    public BigDecimal irppMensuel(BigDecimal brutTaxable, BigDecimal pension, int annee) {
        if (brutTaxable.compareTo(seuilImposition) < 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal douze = BigDecimal.valueOf(12);
        BigDecimal annuel = brutTaxable.multiply(douze);
        BigDecimal frais = annuel.multiply(fraisProfessionnels).divide(CENT, 6, RoundingMode.HALF_UP).min(plafondFraisProfessionnels);
        BigDecimal revenu = annuel.subtract(frais)
                .subtract(pension.multiply(douze)).subtract(deductionAnnuelle);
        if (revenu.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        // Le revenu imposable s'arrondit au millier inferieur.
        revenu = revenu.divideToIntegralValue(BigDecimal.valueOf(1000)).multiply(BigDecimal.valueOf(1000));
        return CalculFiscal.impot(progressif(irpp, revenu).divide(douze, 6, RoundingMode.HALF_UP), annee);
    }

    public BigDecimal tauxAnciennete(int annees) {
        return annees < ancienneteAPartirDe ? BigDecimal.ZERO
                : anciennetePremierTaux.add(ancienneteParAnnee.multiply(BigDecimal.valueOf((long) annees - ancienneteAPartirDe)));
    }

    BigDecimal tauxFamille(RegimeCnps regime) {
        return switch (regime) {
            case GENERAL -> familleGeneral;
            case AGRICOLE -> familleAgricole;
            case ENSEIGNEMENT -> familleEnseignement;
        };
    }

    BigDecimal tauxRisque(GroupeRisque groupe) {
        return switch (groupe) {
            case A -> risqueA;
            case B -> risqueB;
            case C -> risqueC;
        };
    }

    // --- La saisie de l'editeur ---------------------------------------------------------------

    public void verifier() {
        List<String> erreurs = new ArrayList<>();
        for (BigDecimal taux : new BigDecimal[]{fraisProfessionnels, cac, cfcSalarie, cfcEmployeur, fne, pensionSalarie,
                pensionEmployeur, familleGeneral, familleAgricole, familleEnseignement, risqueA, risqueB, risqueC,
                avantageLogement, avantageElectricite, avantageEau, avantageDomestique, avantageVehicule,
                avantageNourriture, avantageTelephone, avantageCarburant, avantageGardiennage, avantageInternet, hsJour1, hsJour2, hsJour3, hsDimanche, hsNuit, anciennetePremierTaux, ancienneteParAnnee}) {
            if (taux == null || taux.signum() < 0 || taux.compareTo(CENT) > 0) {
                erreurs.add("Un taux doit être compris entre 0 et 100");
                break;
            }
        }
        for (BigDecimal montant : new BigDecimal[]{seuilImposition, plafondFraisProfessionnels, deductionAnnuelle, plafondCnps, smig}) {
            if (montant == null || montant.signum() < 0) {
                erreurs.add("Un montant manque ou est négatif");
                break;
            }
        }
        if (ancienneteAPartirDe < 0) {
            erreurs.add("L'ancienneté se compte en années pleines");
        }
        grilleValide(irpp, "de l'IRPP", true, erreurs);
        grilleValide(redevance, "de la redevance audiovisuelle", false, erreurs);
        grilleValide(developpementLocal, "de la taxe de développement local", false, erreurs);
        grilleValide(partSaisissable, "de la part saisissable", true, erreurs);
        if (!erreurs.isEmpty()) {
            throw new InvalidEntityException("Le barème est incomplet", ErrorCodes.PAIE_NOT_VALID, erreurs);
        }
    }

    private static void grilleValide(List<Palier> grille, String nom, boolean taux, List<String> erreurs) {
        boolean juste = grille != null && !grille.isEmpty() && grille.get(grille.size() - 1).jusqua() == null;
        BigDecimal avant = BigDecimal.ZERO;
        for (int i = 0; juste && i < grille.size(); i++) {
            Palier p = grille.get(i);
            juste = p.valeur() != null && p.valeur().signum() >= 0 && (!taux || p.valeur().compareTo(CENT) <= 0)
                    && (i == grille.size() - 1 || (p.jusqua() != null && p.jusqua().compareTo(avant) > 0));
            avant = p.jusqua();
        }
        if (!juste) {
            erreurs.add("La grille " + nom + " doit avoir des bornes croissantes, et une dernière ligne sans borne");
        }
    }

    private static BigDecimal n(String valeur) {
        return new BigDecimal(valeur);
    }

    private static List<Palier> grille(String... lignes) {
        return java.util.Arrays.stream(lignes).map(l -> {
            int i = l.indexOf(':');
            return new Palier(i == 0 ? null : n(l.substring(0, i)), n(l.substring(i + 1)));
        }).toList();
    }
}
