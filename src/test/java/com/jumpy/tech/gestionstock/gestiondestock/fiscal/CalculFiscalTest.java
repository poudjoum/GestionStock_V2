package com.jumpy.tech.gestionstock.gestiondestock.fiscal;

import com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** Les regles du Code general des impots 2026, nombre par nombre. */
class CalculFiscalTest {

    @Test
    void l_acompte_fait_2_2_pour_cent_des_ventes() {
        BigDecimal acompte = CalculFiscal.acompte(new BigDecimal("4500000"));
        assertThat(acompte).isEqualByComparingTo("90000");
        assertThat(CalculFiscal.centimes(acompte)).isEqualByComparingTo("9000");
    }

    /** Article C 40 : chaque classe exclut sa borne haute. */
    @ParameterizedTest
    @CsvSource({"0,20000", "499999,20000", "500000,30000", "1000000,40000", "1500000,50000", "2000000,60000", "2499999,60000",
            "2500000,150000", "5000000,300000", "10000000,500000", "20000000,1000000", "30000000,2000000", "49999999,2000000",
            "60000000,2000000"})
    void l_impot_unique_suit_le_tarif(String ventes, String tarif) {
        assertThat(CalculFiscal.igs(new BigDecimal(ventes), false)).isEqualByComparingTo(tarif);
        assertThat(CalculFiscal.igs(new BigDecimal(ventes), true).multiply(BigDecimal.valueOf(2))).isEqualByComparingTo(tarif);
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
        d.setCategorie(CategorieDepense.FOURNITURES);
        d.setMontantTtc(new BigDecimal(ttc));
        d.setMontantTva(new BigDecimal("5000"));
        d.setMoyen(moyen);
        d.setFactureElectronique(true);
        d.setNiuFournisseur("M012345678901A");
        return d;
    }
}
