package com.jumpy.tech.gestionstock.gestiondestock.paie;

import com.jumpy.tech.gestionstock.gestiondestock.paie.CalculPaie.ARendre;
import com.jumpy.tech.gestionstock.gestiondestock.paie.CalculPaie.Avantages;
import com.jumpy.tech.gestionstock.gestiondestock.paie.CalculPaie.Dispense;
import com.jumpy.tech.gestionstock.gestiondestock.paie.CalculPaie.Entree;
import com.jumpy.tech.gestionstock.gestiondestock.paie.CalculPaie.HeuresSup;
import com.jumpy.tech.gestionstock.gestiondestock.paie.CalculPaie.Ligne;
import com.jumpy.tech.gestionstock.gestiondestock.paie.CalculPaie.Prime;
import com.jumpy.tech.gestionstock.gestiondestock.paie.CalculPaie.Resultat;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Le calcul du bulletin, contre des exemples publies et des comptes refaits a la main. */
class CalculPaieTest {

    private static final Bareme BAREME = Bareme.parDefaut();
    private static final BigDecimal ZERO = BigDecimal.ZERO;

    @Test
    void quatre_cent_mille_francs_comme_dans_l_exemple_publie() {
        Resultat r = simple("400000");
        assertThat(retenue(r, "PENSION")).isEqualByComparingTo("16800");
        assertThat(retenue(r, "IRPP")).isEqualByComparingTo("24892");
        assertThat(retenue(r, "CAC")).isEqualByComparingTo("2489");
        assertThat(retenue(r, "CFC")).isEqualByComparingTo("4000");
        assertThat(retenue(r, "RAV")).isEqualByComparingTo("4550");
        assertThat(retenue(r, "TDL")).isEqualByComparingTo("2250");
        assertThat(r.netAPayer()).isEqualByComparingTo("345019");
        // 16 800 + 28 000 + 7 000 + 6 000 + 4 000 a la charge du commerce.
        assertThat(r.chargesPatronales()).isEqualByComparingTo("61800");
    }

    @Test
    void au_dela_du_plafond_la_pension_ne_monte_plus() {
        Resultat r = simple("850000");
        assertThat(r.baseCnps()).isEqualByComparingTo("750000");
        assertThat(retenue(r, "PENSION")).isEqualByComparingTo("31500");
        assertThat(retenue(r, "IRPP")).isEqualByComparingTo("107642");
        // L'accident du travail, lui, porte sur tout le salaire.
        assertThat(charge(r, "RISQUE")).isEqualByComparingTo("14875");
    }

    @Test
    void les_frais_professionnels_s_arretent_a_quatre_millions_huit_cent_mille() {
        // CGI, article 34 : 24 000 000 - 4 800 000 - 378 000 - 500 000 = 18 322 000, soit 5 512 700 F d'impot par an.
        assertThat(retenue(simple("2000000"), "IRPP")).isEqualByComparingTo("459392");
    }

    @Test
    void le_credit_foncier_et_le_fne_portent_sur_le_millier_inferieur() {
        Resultat r = simple("83600");
        assertThat(retenue(r, "CFC")).isEqualByComparingTo("830");
        assertThat(charge(r, "CFC")).isEqualByComparingTo("1245");
        assertThat(charge(r, "FNE")).isEqualByComparingTo("830");
    }

    @Test
    void l_enseignement_prive_ne_doit_ni_credit_foncier_patronal_ni_fne() {
        Resultat r = CalculPaie.calculer(new Entree(n("400000"), n("40"), 0, true, List.of(), List.of(), ZERO, Avantages.AUCUN,
                n("26"), n("26"), HeuresSup.AUCUNE, RegimeCnps.ENSEIGNEMENT, GroupeRisque.A, List.of(), Dispense.AUCUNE), BAREME, 2026);
        assertThat(charge(r, "CFC")).isZero();
        assertThat(charge(r, "FNE")).isZero();
        assertThat(retenue(r, "CFC")).isEqualByComparingTo("4000");
    }

    @Test
    void un_salarie_handicape_ne_paie_que_la_cnps_et_la_redevance() {
        Resultat r = dispense(Dispense.HANDICAP);
        assertThat(retenue(r, "IRPP")).isZero();
        assertThat(retenue(r, "CAC")).isZero();
        assertThat(retenue(r, "TDL")).isZero();
        assertThat(retenue(r, "CFC")).isZero();
        // 400 000 - 16 800 de pension - 4 550 de redevance.
        assertThat(r.netAPayer()).isEqualByComparingTo("378650");
        // La CNPS seule : 16 800 + 28 000 + 7 000.
        assertThat(r.chargesPatronales()).isEqualByComparingTo("51800");
    }

    @Test
    void un_premier_emploi_n_exempte_que_le_commerce() {
        Resultat r = dispense(Dispense.PREMIER_EMPLOI);
        assertThat(r.netAPayer()).isEqualByComparingTo("345019");
        assertThat(r.chargesPatronales()).isEqualByComparingTo("51800");
    }

    /** Loi de finances 2027, article L 7 quater : l'impot au franc inferieur, la CNPS comme avant. */
    @Test
    void des_2027_les_impots_s_arrondissent_au_franc_inferieur() {
        for (String salaire : List.of("100000", "137777", "215350", "333333", "400000", "850000")) {
            Resultat avant = annee(salaire, 2026);
            Resultat apres = annee(salaire, 2027);
            assertThat(retenue(apres, "PENSION")).isEqualByComparingTo(retenue(avant, "PENSION"));
            assertThat(charge(apres, "FAMILLE")).isEqualByComparingTo(charge(avant, "FAMILLE"));
            for (String impot : List.of("IRPP", "CAC", "CFC", "RAV", "TDL")) {
                assertThat(retenue(avant, impot).subtract(retenue(apres, impot))).isBetween(ZERO, BigDecimal.ONE);
            }
        }
        // 850 000 F : 107 641,67 F d'IRPP par mois, puis 10 764,1 F pour la commune.
        assertThat(retenue(annee("850000", 2026), "IRPP")).isEqualByComparingTo("107642");
        assertThat(retenue(annee("850000", 2027), "IRPP")).isEqualByComparingTo("107641");
        assertThat(retenue(annee("850000", 2027), "CAC")).isEqualByComparingTo("10764");
    }

    private static Resultat annee(String salaire, int annee) {
        return CalculPaie.calculer(new Entree(n(salaire), n("40"), 0, true, List.of(), List.of(), ZERO, Avantages.AUCUN,
                n("26"), n("26"), HeuresSup.AUCUNE, RegimeCnps.GENERAL, GroupeRisque.A, List.of(), Dispense.AUCUNE), BAREME, annee);
    }

    private static Resultat dispense(Dispense dispense) {
        return CalculPaie.calculer(new Entree(n("400000"), n("40"), 0, true, List.of(), List.of(), ZERO, Avantages.AUCUN,
                n("26"), n("26"), HeuresSup.AUCUNE, RegimeCnps.GENERAL, GroupeRisque.A, List.of(), dispense), BAREME, 2026);
    }

    @Test
    void au_smig_ni_impot_ni_credit_foncier() {
        Resultat r = simple("60000");
        assertThat(r.lignes()).extracting(Ligne::code).doesNotContain("IRPP", "CAC", "TDL");
        assertThat(retenue(r, "CFC")).isZero();
        assertThat(r.netAPayer()).isEqualByComparingTo("56730");
    }

    @Test
    void un_mois_incomplet_se_paie_au_prorata() {
        Resultat r = calculer("260000", 0, "26000", Avantages.AUCUN, "13", HeuresSup.AUCUNE, List.of(), List.of());
        assertThat(r.brut()).isEqualByComparingTo("143000");
        // Le transport n'entre pas dans l'assiette.
        assertThat(r.brutTaxable()).isEqualByComparingTo("130000");
    }

    @Test
    void un_mois_sans_un_jour_paye_ne_retient_rien() {
        Resultat r = calculer("260000", 5, "26000", Avantages.AUCUN, "0", HeuresSup.AUCUNE, List.of(), List.of());
        assertThat(r.brut()).isZero();
        assertThat(r.retenues()).isZero();
        assertThat(r.netAPayer()).isZero();
    }

    @Test
    void l_anciennete_compte_a_partir_de_deux_ans() {
        assertThat(gain(calculer("100000", 1, "0", Avantages.AUCUN, "26", HeuresSup.AUCUNE, List.of(), List.of()), "ANCIENNETE")).isZero();
        assertThat(gain(calculer("100000", 2, "0", Avantages.AUCUN, "26", HeuresSup.AUCUNE, List.of(), List.of()), "ANCIENNETE"))
                .isEqualByComparingTo("4000");
        assertThat(gain(calculer("100000", 5, "0", Avantages.AUCUN, "26", HeuresSup.AUCUNE, List.of(), List.of()), "ANCIENNETE"))
                .isEqualByComparingTo("10000");
    }

    @Test
    void les_heures_supplementaires_suivent_le_decret() {
        // 173 333 / 173,33 = 1 000 F de l'heure : 8 a +20 %, 2 a +30 %, 1 de nuit a +50 %.
        HeuresSup h = new HeuresSup(n("8"), n("2"), ZERO, ZERO, n("1"));
        Resultat r = calculer("173333", 0, "0", Avantages.AUCUN, "26", h, List.of(), List.of());
        assertThat(gain(r, "HEURES_SUP")).isEqualByComparingTo("13700");
    }

    @Test
    void un_avantage_en_nature_est_impose_mais_pas_verse() {
        Resultat r = calculer("200000", 0, "0", new Avantages(true, false, true, false, 0, 0, false, false, false, false), "26", HeuresSup.AUCUNE, List.of(), List.of());
        assertThat(r.brut()).isEqualByComparingTo("200000");
        assertThat(r.brutTaxable()).isEqualByComparingTo("234000");
    }

    @Test
    void le_telephone_le_carburant_le_gardiennage_et_internet_s_evaluent_aussi() {
        Resultat r = calculer("200000", 0, "0", new Avantages(false, false, false, false, 0, 0, true, true, true, true), "26",
                HeuresSup.AUCUNE, List.of(), List.of());
        assertThat(r.brutTaxable()).isEqualByComparingTo("250000");
    }

    @Test
    void un_remboursement_de_frais_n_est_pas_impose() {
        Resultat r = calculer("200000", 0, "0", Avantages.AUCUN, "26", HeuresSup.AUCUNE,
                List.of(new Prime("Frais", n("15000"), false, false), new Prime("Rendement", n("10000"), true, false)), List.of());
        assertThat(r.brut()).isEqualByComparingTo("225000");
        assertThat(r.brutTaxable()).isEqualByComparingTo("210000");
    }

    @Test
    void l_acompte_se_reprend_en_entier_et_l_avance_dans_la_part_saisissable() {
        // Net de 56 730 F : part saisissable 1 875 + 3 750 + 4 807,5 = 10 433 F.
        Resultat r = calculer("60000", 0, "0", Avantages.AUCUN, "26", HeuresSup.AUCUNE, List.of(),
                List.of(new ARendre(1L, TypeAvance.AVANCE, n("50000"), n("25000")),
                        new ARendre(2L, TypeAvance.ACOMPTE, n("20000"), n("20000"))));
        assertThat(retenue(r, "ACOMPTE")).isEqualByComparingTo("20000");
        assertThat(retenue(r, "AVANCE")).isEqualByComparingTo("10433");
        assertThat(r.netAPayer()).isEqualByComparingTo("26297");
    }

    @Test
    void le_net_ne_descend_jamais_sous_zero() {
        Resultat r = calculer("60000", 0, "0", Avantages.AUCUN, "26", HeuresSup.AUCUNE, List.of(),
                List.of(new ARendre(1L, TypeAvance.ACOMPTE, n("90000"), n("90000")), new ARendre(2L, TypeAvance.AVANCE, n("5000"), n("5000"))));
        assertThat(r.netAPayer()).isZero();
        assertThat(r.reprises()).hasSize(1);
    }

    private static Resultat simple(String salaire) {
        return calculer(salaire, 0, "0", Avantages.AUCUN, "26", HeuresSup.AUCUNE, List.of(), List.of());
    }

    private static Resultat calculer(String salaire, int anciennete, String transport, Avantages avantages, String jours,
                                     HeuresSup heures, List<Prime> primes, List<ARendre> avances) {
        return CalculPaie.calculer(new Entree(n(salaire), n("40"), anciennete, true, primes, List.of(), n(transport), avantages,
                n("26"), n(jours), heures, RegimeCnps.GENERAL, GroupeRisque.A, avances, Dispense.AUCUNE), BAREME, 2026);
    }

    private static BigDecimal retenue(Resultat r, String code) {
        return somme(r, code, Ligne::retenue);
    }

    private static BigDecimal gain(Resultat r, String code) {
        return somme(r, code, Ligne::gain);
    }

    private static BigDecimal charge(Resultat r, String code) {
        return somme(r, code, Ligne::chargePatronale);
    }

    private static BigDecimal somme(Resultat r, String code, java.util.function.Function<Ligne, BigDecimal> quoi) {
        return r.lignes().stream().filter(l -> l.code().equals(code)).map(quoi).filter(java.util.Objects::nonNull)
                .reduce(ZERO, BigDecimal::add);
    }

    private static BigDecimal n(String valeur) {
        return new BigDecimal(valeur);
    }
}
