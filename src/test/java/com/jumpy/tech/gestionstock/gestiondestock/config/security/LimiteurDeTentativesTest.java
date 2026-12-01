package com.jumpy.tech.gestionstock.gestiondestock.config.security;

import com.jumpy.tech.gestionstock.gestiondestock.exception.AccesRefuseException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LimiteurDeTentativesTest {

    private final LimiteurDeTentatives limiteur = new LimiteurDeTentatives();
    private Instant maintenant = Instant.parse("2027-01-10T09:00:00Z");

    @BeforeEach
    void horloge() {
        limiteur.regler(Clock.fixed(maintenant, ZoneOffset.UTC));
    }

    private void avancer(Duration duree) {
        maintenant = maintenant.plus(duree);
        limiteur.regler(Clock.fixed(maintenant, ZoneOffset.UTC));
    }

    private void echouer(String compte, String poste, int fois) {
        for (int i = 0; i < fois; i++) {
            limiteur.echec("personnel", compte, poste);
        }
    }

    @Test
    void cinq_echecs_sur_un_compte_depuis_un_poste_bloquent_ce_couple() {
        echouer("gerant", "1.1.1.1", LimiteurDeTentatives.ECHECS_PAR_COMPTE_ET_POSTE);

        assertThatThrownBy(() -> limiteur.verifier("personnel", "Gerant ", "1.1.1.1"))
                .isInstanceOf(AccesRefuseException.class)
                .hasMessageContaining("Réessayez dans 15 minutes")
                .satisfies(e -> assertThat(((AccesRefuseException) e).getStatut()).isEqualTo(429));
        // Le vrai gerant, depuis son poste, n'est pas gene par celui qui s'acharne ailleurs.
        assertThatCode(() -> limiteur.verifier("personnel", "gerant", "2.2.2.2")).doesNotThrowAnyException();
        // Et les compteurs d'un espace ne touchent pas l'autre.
        assertThatCode(() -> limiteur.verifier("fidelite", "gerant", "1.1.1.1")).doesNotThrowAnyException();
    }

    @Test
    void le_blocage_se_leve_apres_la_fenetre() {
        echouer("gerant", "1.1.1.1", LimiteurDeTentatives.ECHECS_PAR_COMPTE_ET_POSTE);
        avancer(LimiteurDeTentatives.FENETRE);

        assertThatCode(() -> limiteur.verifier("personnel", "gerant", "1.1.1.1")).doesNotThrowAnyException();
    }

    @Test
    void une_connexion_reussie_efface_les_echecs_du_couple() {
        echouer("gerant", "1.1.1.1", LimiteurDeTentatives.ECHECS_PAR_COMPTE_ET_POSTE - 1);
        limiteur.succes("personnel", "gerant", "1.1.1.1");
        echouer("gerant", "1.1.1.1", LimiteurDeTentatives.ECHECS_PAR_COMPTE_ET_POSTE - 1);

        assertThatCode(() -> limiteur.verifier("personnel", "gerant", "1.1.1.1")).doesNotThrowAnyException();
    }

    @Test
    void un_poste_qui_essaie_beaucoup_de_comptes_est_bloque() {
        for (int i = 0; i < LimiteurDeTentatives.ECHECS_PAR_POSTE; i++) {
            limiteur.echec("personnel", "compte-" + i, "6.6.6.6");
        }
        assertThatThrownBy(() -> limiteur.verifier("personnel", "nouveau", "6.6.6.6"))
                .isInstanceOf(AccesRefuseException.class);
    }

    @Test
    void une_attaque_repartie_sur_un_compte_finit_par_le_freiner() {
        for (int i = 0; i < LimiteurDeTentatives.ECHECS_PAR_COMPTE; i++) {
            limiteur.echec("personnel", "gerant", "10.0.0." + i);
        }
        assertThatThrownBy(() -> limiteur.verifier("personnel", "gerant", "10.9.9.9"))
                .isInstanceOf(AccesRefuseException.class);
    }
}
