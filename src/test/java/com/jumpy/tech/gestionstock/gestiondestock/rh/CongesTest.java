package com.jumpy.tech.gestionstock.gestiondestock.rh;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Les jours ouvrables du calendrier camerounais, et le solde de conges. */
class CongesTest {

    private static final BigDecimal LEGAL = new BigDecimal("1.5");

    @Test
    void les_dimanches_et_les_jours_feries_ne_comptent_pas() {
        // Du 1er au 31 mai 2026 : 26 jours sans les dimanches, moins le 1er, le 14 (Ascension) et le 20.
        assertThat(JoursOuvrables.entre(LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 31))).isEqualTo(23);
        assertThat(JoursOuvrables.paques(2026)).isEqualTo(LocalDate.of(2026, 4, 5));
        assertThat(JoursOuvrables.paques(2027)).isEqualTo(LocalDate.of(2027, 3, 28));
        assertThat(JoursOuvrables.ouvrable(LocalDate.of(2026, 4, 3))).isFalse();
        assertThat(JoursOuvrables.entre(LocalDate.of(2026, 5, 2), LocalDate.of(2026, 5, 1))).isZero();
    }

    @Test
    void un_an_de_service_donne_dix_huit_jours() {
        assertThat(solde(employe(Sexe.M, "2025-01-01"), "2025-12-31")).isEqualByComparingTo("18");
        assertThat(solde(employe(Sexe.M, "2025-01-01"), "2025-06-29")).isEqualByComparingTo("7.5");
    }

    @Test
    void cinq_ans_de_service_donnent_deux_jours_de_plus_par_an() {
        // 60 mois, plus 2 jours au cinquieme anniversaire.
        assertThat(solde(employe(Sexe.M, "2020-01-01"), "2025-01-01")).isEqualByComparingTo("92");
    }

    @Test
    void une_mere_a_deux_jours_par_enfant_de_moins_de_six_ans() {
        Employe mere = employe(Sexe.F, "2025-01-01");
        mere.getEnfants().addAll(List.of(LocalDate.of(2022, 5, 1), LocalDate.of(2015, 5, 1)));
        assertThat(solde(mere, "2026-01-01")).isEqualByComparingTo("20");
        Employe pere = employe(Sexe.M, "2025-01-01");
        pere.getEnfants().add(LocalDate.of(2022, 5, 1));
        assertThat(solde(pere, "2026-01-01")).isEqualByComparingTo("18");
    }

    @Test
    void les_conges_pris_se_deduisent_et_l_absence_injustifiee_n_ouvre_rien() {
        CongeEmploye pris = conge(TypeConge.ANNUEL, "2025-08-04", "2025-08-09", "6");
        CongeEmploye absent = conge(TypeConge.INJUSTIFIEE, "2025-03-01", "2025-03-31", "26");
        assertThat(solde(employe(Sexe.M, "2025-01-01"), "2025-12-31", pris, absent)).isEqualByComparingTo("10.5");
    }

    @Test
    void le_solde_repris_remplace_le_passe() {
        Employe e = employe(Sexe.M, "2015-01-01");
        e.setCongesReprise(new BigDecimal("12"));
        e.setCongesRepriseLe(LocalDate.of(2026, 1, 1));
        assertThat(solde(e, "2026-06-30")).isEqualByComparingTo("21");
    }

    private static BigDecimal solde(Employe e, String jour, CongeEmploye... conges) {
        return SoldeConges.au(LocalDate.parse(jour), e, List.of(conges), LEGAL).solde();
    }

    private static Employe employe(Sexe sexe, String embauche) {
        Employe e = new Employe();
        e.setSexe(sexe);
        e.setEmbauche(LocalDate.parse(embauche));
        return e;
    }

    private static CongeEmploye conge(TypeConge type, String debut, String fin, String jours) {
        CongeEmploye c = new CongeEmploye();
        c.setType(type);
        c.setDebut(LocalDate.parse(debut));
        c.setFin(LocalDate.parse(fin));
        c.setJours(new BigDecimal(jours));
        return c;
    }
}
