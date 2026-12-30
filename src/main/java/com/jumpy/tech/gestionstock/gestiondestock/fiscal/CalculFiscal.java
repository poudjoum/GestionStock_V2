package com.jumpy.tech.gestionstock.gestiondestock.fiscal;

import com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Month;

/**
 * Les regles du Code general des impots, edition 2026, sans base ni date du jour. Ce que change la loi de
 * finances 2027 depend de l'annee ; ses chiffres sont lus sur le texte promulgue, la loi 2026/006 du
 * 24 decembre 2026.
 *
 * - Acompte mensuel au reel : 2 % des ventes hors taxe, plus 10 % de centimes additionnels
 *   communaux (articles 21 et 91).
 * - TVA deductible (articles 143 et 144) : regime du reel, facture electronique d'un fournisseur
 *   identifie, et pas d'especes a partir de 100 000 F. Des 2027, l'avis de debit d'une banque vaut facture.
 * - IGS : un tarif par tranche de ventes annuelles, reduit de moitie pour l'adherent d'un centre de
 *   gestion agree (articles C 38 a C 41). L'annee est celle des ventes, pas celle du paiement.
 * - Arrondis des 2027 (article L 7 quater) : la base au millier inferieur, l'impot au franc inferieur.
 * - Timbre des 2027 (article 470 ter) : 1 % de ce que le client paie en especes, a partir de 100 000 F.
 */
public final class CalculFiscal {

    static final BigDecimal TAUX_NORMAL = new BigDecimal("19.25");
    public static final BigDecimal ESPECES_MAX = new BigDecimal("100000");
    /** A partir de ces ventes, un commerce a l'IGS depose aussi une declaration annuelle detaillee (article C 44). */
    static final BigDecimal IGS_DSF = new BigDecimal("10000000");

    private static final BigDecimal ACOMPTE = new BigDecimal("0.02");
    private static final BigDecimal CENTIMES = new BigDecimal("0.10");
    private static final BigDecimal TIMBRE = new BigDecimal("0.01");
    private static final BigDecimal MILLE = BigDecimal.valueOf(1000);
    public static final int LOI_2027 = 2027;
    /** Borne haute exclue de chaque classe, et son tarif. */
    private static final long[][] IGS_2026 = {
            {500_000, 20_000}, {1_000_000, 30_000}, {1_500_000, 40_000}, {2_000_000, 50_000}, {2_500_000, 60_000},
            {5_000_000, 150_000}, {10_000_000, 300_000}, {20_000_000, 500_000}, {30_000_000, 1_000_000},
            {50_000_000, 2_000_000}};
    private static final long[][] IGS_2027 = {
            {500_000, 20_000}, {1_000_000, 30_000}, {1_500_000, 40_000}, {2_000_000, 50_000}, {2_500_000, 60_000},
            {5_000_000, 100_000}, {7_500_000, 240_000}, {10_000_000, 300_000}, {15_000_000, 400_000},
            {20_000_000, 600_000}, {30_000_000, 800_000}, {50_000_000, 1_200_000}};

    private CalculFiscal() {
    }

    public record Tva(BigDecimal aPayer, BigDecimal creditReporte) {
    }

    public static BigDecimal franc(BigDecimal montant) {
        return montant.setScale(0, RoundingMode.HALF_UP);
    }

    /** La base sur laquelle un impot se calcule. */
    public static BigDecimal base(BigDecimal montant, int annee) {
        return annee >= LOI_2027 ? montant.divideToIntegralValue(MILLE).multiply(MILLE) : montant;
    }

    /** Un impot du, en francs entiers. */
    public static BigDecimal impot(BigDecimal montant, int annee) {
        return montant.setScale(0, annee >= LOI_2027 ? RoundingMode.DOWN : RoundingMode.HALF_UP);
    }

    public static BigDecimal acompte(BigDecimal ventes, int annee) {
        return impot(base(ventes.max(BigDecimal.ZERO), annee).multiply(ACOMPTE), annee);
    }

    public static BigDecimal centimes(BigDecimal acompte, int annee) {
        return impot(acompte.multiply(CENTIMES), annee);
    }

    /** Le timbre du sur tout ce qu'une facture a recu en especes depuis 2027 : les versements s'additionnent. */
    public static BigDecimal timbre(BigDecimal especes) {
        return especes.compareTo(ESPECES_MAX) < 0 ? BigDecimal.ZERO : impot(base(especes, LOI_2027).multiply(TIMBRE), LOI_2027);
    }

    /** Ce qui depasse en deductible n'est pas rendu : il se reporte sur le mois suivant. */
    public static Tva tva(BigDecimal collectee, BigDecimal deductible, BigDecimal creditAnterieur) {
        BigDecimal net = collectee.subtract(deductible).subtract(creditAnterieur);
        return new Tva(net.max(BigDecimal.ZERO), net.negate().max(BigDecimal.ZERO));
    }

    /** L'impot unique sur les ventes faites pendant `annee`. */
    public static BigDecimal igs(BigDecimal ventes, boolean adherentCga, int annee) {
        long[][] classes = annee >= LOI_2027 ? IGS_2027 : IGS_2026;
        long tarif = classes[classes.length - 1][1];
        for (long[] classe : classes) {
            if (ventes.compareTo(BigDecimal.valueOf(classe[0])) < 0) {
                tarif = classe[1];
                break;
            }
        }
        return BigDecimal.valueOf(adherentCga ? tarif / 2 : tarif);
    }

    public static BigDecimal plafondIgs(ActiviteFiscale activite) {
        return BigDecimal.valueOf(activite == ActiviteFiscale.LIBERALE ? 30_000_000 : 50_000_000);
    }

    /** Pourquoi cette TVA ne se deduit pas ; nul quand elle se deduit, ou qu'il n'y en a pas. */
    public static String refusDeduction(RegimeFiscal regime, Depense d) {
        if (d.getMontantTva().signum() == 0) {
            return null;
        }
        if (regime != RegimeFiscal.REEL) {
            return "Avec l'impôt unique (IGS), la TVA payée ne se récupère pas";
        }
        if (d.getCategorie() == CategorieDepense.RECEPTION) {
            return "La TVA des restaurants, hôtels et réceptions ne se récupère pas";
        }
        // Article 143 (5) : l'avis de debit remplace la facture, mais il porte aussi le NIU de la banque.
        boolean avisDeDebit = d.getCategorie() == CategorieDepense.BANQUE && d.getJour().getYear() >= LOI_2027;
        if (avisDeDebit && d.getNiuFournisseur() == null) {
            return "Il faut le NIU de la banque, écrit sur l'avis de débit";
        }
        if (!avisDeDebit && (!d.isFactureElectronique() || d.getNiuFournisseur() == null)) {
            return "Il faut une facture électronique et le NIU du fournisseur";
        }
        if (d.getMoyen() == ModeReglement.ESPECES && d.getMontantTtc().compareTo(ESPECES_MAX) >= 0) {
            return "Payée en espèces : à partir de 100 000 F, la TVA ne se récupère plus";
        }
        return null;
    }

    /** La declaration annuelle des ventes de `annee`, deposee l'annee suivante. */
    public static LocalDate echeanceAnnuelle(ReglagesFiscaux r, int annee) {
        if (r.getRegime() == RegimeFiscal.IGS) {
            return LocalDate.of(annee + 1, Month.MAY, 15);
        }
        // Une entreprise individuelle au reel paie son solde au 15 mars (articles 74 et 91).
        if (!r.isSociete()) {
            return LocalDate.of(annee + 1, Month.MARCH, 15);
        }
        return LocalDate.of(annee + 1, switch (r.getCentre()) {
            case GRANDES -> Month.MARCH;
            case MOYENNES -> Month.APRIL;
            case LOCAL -> Month.MAY;
        }, 15);
    }
}
