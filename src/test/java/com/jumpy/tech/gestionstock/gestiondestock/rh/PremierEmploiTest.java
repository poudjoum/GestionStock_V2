package com.jumpy.tech.gestionstock.gestiondestock.rh;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** Article 105 : la loi de finances 2027 n'elargit la dispense que pour les femmes. */
class PremierEmploiTest {

    @ParameterizedTest
    @CsvSource({"F,2026-12-31,35,3", "M,2026-12-31,35,3", "F,2027-01-01,40,5", "M,2027-01-01,35,3"})
    void l_age_et_la_duree_suivent_le_sexe_et_la_signature(Sexe sexe, LocalDate signature, int age, int duree) {
        assertThat(Employe.ageLimitePremierEmploi(sexe, signature)).isEqualTo(age);
        Employe e = new Employe();
        e.setSexe(sexe);
        e.setPremierEmploiLe(signature);
        assertThat(e.dispensePremierEmploi(signature.minusDays(1))).isFalse();
        assertThat(e.dispensePremierEmploi(signature)).isTrue();
        assertThat(e.dispensePremierEmploi(signature.plusYears(duree).minusDays(1))).isTrue();
        assertThat(e.dispensePremierEmploi(signature.plusYears(duree))).isFalse();
    }
}
