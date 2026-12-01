package com.jumpy.tech.gestionstock.gestiondestock.importation;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EnTeteDeClasseurTest {

    @Test
    void le_libelle_du_modele_et_l_ancien_en_tete_brut_ont_la_meme_cle() {
        assertThat(EnTeteDeClasseur.cle("Prix HT *")).isEqualTo("prix_ht");
        assertThat(EnTeteDeClasseur.cle("prix_ht")).isEqualTo("prix_ht");
        assertThat(EnTeteDeClasseur.cle("Taux de TVA (%)")).isEqualTo("taux_tva");
        assertThat(EnTeteDeClasseur.cle("Seuil d'alerte")).isEqualTo("seuil_alerte");
        assertThat(EnTeteDeClasseur.cle("seuil_alerte")).isEqualTo("seuil_alerte");
        assertThat(EnTeteDeClasseur.cle("Code-barres")).isEqualTo("code_barres");
        assertThat(EnTeteDeClasseur.cle("Téléphone *")).isEqualTo("telephone");
        assertThat(EnTeteDeClasseur.cle(" Désignation ")).isEqualTo("designation");
    }
}
