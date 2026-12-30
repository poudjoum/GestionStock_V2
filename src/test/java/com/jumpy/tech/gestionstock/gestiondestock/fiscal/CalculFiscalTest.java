package com.jumpy.tech.gestionstock.gestiondestock.fiscal;

import com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** Les regles du Code general des impots 2026, et de la loi de finances 2027 (loi 2026/006), nombre par nombre. */
class CalculFiscalTest {

    @Test
    void l_acompte_fait_2_2_pour_cent_des_ventes() {
        BigDecimal acompte = CalculFiscal.acompte(new BigDecimal("4500000"), 2026);
        assertThat(acompte).isEqualByComparingTo("90000");
        assertThat(CalculFiscal.centimes(acompte, 2026)).isEqualByComparingTo("9000");
    }

    /** Article L 7 quater : la base au millier inferieur, l'impot au franc inferieur. */
    @Test
    void des_2027_tout_s_arrondit_vers_le_bas() {
        BigDecimal ventes = new BigDecimal("4567890");
        BigDecimal avant = CalculFiscal.acompte(ventes, 2026);
        assertThat(avant).isEqualByComparingTo("91358");
        assertThat(CalculFiscal.centimes(avant, 2026)).isEqualByComparingTo("9136");
        BigDecimal apres = CalculFiscal.acompte(ventes, 2027);
        assertThat(apres).isEqualByComparingTo("91340");
        assertThat(CalculFiscal.centimes(new BigDecimal("91358"), 2027)).isEqualByComparingTo("9135");
    }

    /** Article 470 ter : 1 % a partir de 100 000 F, sur le millier inferieur. */
    @ParameterizedTest
    @CsvSource({"0,0", "99999.99,0", "100000,1000", "100999,1000", "101000,1010", "250000,2500", "1234567.80,12340"})
    void le_timbre_fait_1_pour_cent_des_especes(String especes, String timbre) {
        assertThat(CalculFiscal.timbre(new BigDecimal(especes))).isEqualByComparingTo(timbre);
    }

    /** Article C 40 : chaque classe exclut sa borne haute. */
    @ParameterizedTest
    @CsvSource({"0,20000", "499999,20000", "500000,30000", "999999,30000", "1000000,40000", "1499999,40000", "1500000,50000",
            "1999999,50000", "2000000,60000", "2499999,60000", "2500000,150000", "4999999,150000", "5000000,300000",
            "9999999,300000", "10000000,500000", "19999999,500000", "20000000,1000000", "29999999,1000000",
            "30000000,2000000", "49999999,2000000", "60000000,2000000"})
    void l_impot_unique_2026_suit_ses_dix_classes(String ventes, String tarif) {
        tarif(ventes, 2026, tarif);
        tarif(ventes, 2025, tarif);
    }

    @ParameterizedTest
    @CsvSource({"0,20000", "499999,20000", "500000,30000", "999999,30000", "1000000,40000", "1499999,40000", "1500000,50000",
            "1999999,50000", "2000000,60000", "2499999,60000", "2500000,100000", "4999999,100000", "5000000,240000",
            "7499999,240000", "7500000,300000", "9999999,300000", "10000000,400000", "14999999,400000", "15000000,600000",
            "19999999,600000", "20000000,800000", "29999999,800000", "30000000,1200000", "49999999,1200000", "60000000,1200000"})
    void l_impot_unique_2027_suit_ses_douze_classes(String ventes, String tarif) {
        tarif(ventes, 2027, tarif);
        tarif(ventes, 2028, tarif);
    }

    private static void tarif(String ventes, int annee, String tarif) {
        assertThat(CalculFiscal.igs(new BigDecimal(ventes), false, annee)).isEqualByComparingTo(tarif);
        assertThat(CalculFiscal.igs(new BigDecimal(ventes), true, annee).multiply(BigDecimal.valueOf(2))).isEqualByComparingTo(tarif);
    }

    @Test
    void l_avis_de_debit_d_une_banque_vaut_facture_des_2027() {
        Depense d = depense("50000", ModeReglement.VIREMENT);
        d.setCategorie(CategorieDepense.BANQUE);
        d.setFactureElectronique(false);
        d.setJour(LocalDate.of(2026, 12, 31));
        assertThat(CalculFiscal.refusDeduction(RegimeFiscal.REEL, d)).contains("facture électronique");
        d.setJour(LocalDate.of(2027, 1, 1));
        assertThat(CalculFiscal.refusDeduction(RegimeFiscal.REEL, d)).isNull();
        d.setNiuFournisseur(null);
        assertThat(CalculFiscal.refusDeduction(RegimeFiscal.REEL, d)).contains("NIU de la banque");
        d = depense("50000", ModeReglement.VIREMENT);
        d.setFactureElectronique(false);
        d.setJour(LocalDate.of(2027, 1, 1));
        assertThat(CalculFiscal.refusDeduction(RegimeFiscal.REEL, d)).contains("facture électronique");
    }

    @Test
    void le_trop_de_tva_payee_se_reporte() {
        CalculFiscal.Tva t = CalculFiscal.tva(new BigDecimal("100"), new BigDecimal("130"), new BigDecimal("20"));
        assertThat(t.aPayer()).isEqualByComparingTo("0");
        assertThat(t.creditReporte()).isEqualByComparingTo("50");
        t = CalculFiscal.tva(new BigDecimal("100"), new BigDecimal("30"), new BigDecimal("50"));
        assertThat(t.aPayer()).isEqualByComparingTo("20");
        assertThat(t.creditReporte()).isEqualByComparingTo("0");
    }

    @Test
    void la_tva_ne_se_recupere_qu_a_ses_conditions() {
        Depense d = depense("99999", ModeReglement.ESPECES);
        assertThat(CalculFiscal.refusDeduction(RegimeFiscal.REEL, d)).isNull();
        assertThat(CalculFiscal.refusDeduction(RegimeFiscal.IGS, d)).contains("IGS");
        d.setMontantTtc(new BigDecimal("100000"));
        assertThat(CalculFiscal.refusDeduction(RegimeFiscal.REEL, d)).contains("espèces");
        d.setMoyen(ModeReglement.VIREMENT);
        assertThat(CalculFiscal.refusDeduction(RegimeFiscal.REEL, d)).isNull();
        d.setNiuFournisseur(null);
        assertThat(CalculFiscal.refusDeduction(RegimeFiscal.REEL, d)).contains("NIU");
        d = depense("50000", ModeReglement.VIREMENT);
        d.setFactureElectronique(false);
        assertThat(CalculFiscal.refusDeduction(RegimeFiscal.REEL, d)).contains("facture électronique");
        d.setCategorie(CategorieDepense.RECEPTION);
        assertThat(CalculFiscal.refusDeduction(RegimeFiscal.REEL, d)).contains("restaurants");
    }

    @Test
    void la_declaration_annuelle_depend_du_centre() {
        ReglagesFiscaux r = new ReglagesFiscaux();
        r.setRegime(RegimeFiscal.REEL);
        r.setSociete(true);
        r.setCentre(CentreImpots.GRANDES);
        assertThat(CalculFiscal.echeanceAnnuelle(r, 2026)).isEqualTo(LocalDate.of(2027, 3, 15));
        r.setCentre(CentreImpots.MOYENNES);
        assertThat(CalculFiscal.echeanceAnnuelle(r, 2026)).isEqualTo(LocalDate.of(2027, 4, 15));
        r.setCentre(CentreImpots.LOCAL);
        assertThat(CalculFiscal.echeanceAnnuelle(r, 2026)).isEqualTo(LocalDate.of(2027, 5, 15));
        r.setSociete(false);
        assertThat(CalculFiscal.echeanceAnnuelle(r, 2026)).isEqualTo(LocalDate.of(2027, 3, 15));
    }

    private static Depense depense(String ttc, ModeReglement moyen) {
        Depense d = new Depense();
        d.setJour(LocalDate.of(2026, 6, 15));
        d.setCategorie(CategorieDepense.FOURNITURES);
        d.setMontantTtc(new BigDecimal(ttc));
        d.setMontantTva(new BigDecimal("5000"));
        d.setMoyen(moyen);
        d.setFactureElectronique(true);
        d.setNiuFournisseur("M012345678901A");
        return d;
    }
}
