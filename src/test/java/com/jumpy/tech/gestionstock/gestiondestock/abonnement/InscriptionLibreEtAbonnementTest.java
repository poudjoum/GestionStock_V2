package com.jumpy.tech.gestionstock.gestiondestock.abonnement;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jumpy.tech.gestionstock.gestiondestock.AbstractIntegrationTest;
import com.jumpy.tech.gestionstock.gestiondestock.abonnement.AbonnementDtos.InscriptionFaiteDto;
import com.jumpy.tech.gestionstock.gestiondestock.abonnement.AbonnementDtos.InscriptionLibreDto;
import com.jumpy.tech.gestionstock.gestiondestock.abonnement.AbonnementDtos.NouveauPaiementDto;
import com.jumpy.tech.gestionstock.gestiondestock.abonnement.AbonnementDtos.ReglagesDto;
import com.jumpy.tech.gestionstock.gestiondestock.config.security.service.UserDetailsImpl;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Entreprise;
import com.jumpy.tech.gestionstock.gestiondestock.entities.FormuleAbonnement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.MoyenPaiement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.StatutAbonnement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Utilisateur;
import com.jumpy.tech.gestionstock.gestiondestock.exception.AccesRefuseException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import com.jumpy.tech.gestionstock.gestiondestock.repository.EntrepriseRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.SiteRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.UtilisateurRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Un commercant s'inscrit seul, configure son commerce, et l'editeur n'intervient que pour l'activer
 * et enregistrer ses paiements. La premiere annee est offerte ; une echeance passee laisse sept jours
 * de grace, puis la porte se ferme.
 */
@AutoConfigureMockMvc
class InscriptionLibreEtAbonnementTest extends AbstractIntegrationTest {

    private static final String API = "/gestiondestock/v1";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private InscriptionLibre inscriptionLibre;
    @Autowired
    private Abonnements abonnements;
    @Autowired
    private RappelsDEcheance rappels;
    @Autowired
    private EntrepriseRepository entrepriseRepository;
    @Autowired
    private UtilisateurRepository utilisateurRepository;
    @Autowired
    private SiteRepository siteRepository;

    @AfterEach
    void oublierLUtilisateur() {
        SecurityContextHolder.clearContext();
    }

    // --- l'inscription ------------------------------------------------------------------------

    @Test
    @org.springframework.transaction.annotation.Transactional
    void l_inscription_cree_un_commerce_en_attente_avec_un_an_offert() {
        InscriptionFaiteDto faite = inscriptionLibre.inscrire(saisie(), ip());

        Entreprise entreprise = entrepriseRepository.findById(faite.idEntreprise()).orElseThrow();
        assertThat(entreprise.isActivee()).isFalse();
        assertThat(entreprise.getAbonnementEcheance()).isEqualTo(LocalDate.now().plusYears(1));
        assertThat(entreprise.getFormule()).isNull();
        assertThat(entreprise.statut(LocalDate.now())).isEqualTo(StatutAbonnement.EN_ATTENTE);
        assertThat(siteRepository.findAllByIdEntrepriseOrderByPrincipalDescNomAsc(entreprise.getId())).hasSize(1);

        Utilisateur gerant = utilisateurRepository.findUtilisateurByUsername(faite.identifiant()).orElseThrow();
        assertThat(gerant.isMotdepasseAChanger()).isFalse();
        assertThat(gerant.getRoles()).extracting(r -> r.getRoleName().name()).containsExactly("ROLE_ADMIN");
    }

    @Test
    void une_inscription_incomplete_ou_en_double_est_refusee() {
        InscriptionLibreDto premiere = saisie();
        inscriptionLibre.inscrire(premiere, ip());

        assertThatThrownBy(() -> inscriptionLibre.inscrire(new InscriptionLibreDto("Boutique", "690000000", null,
                "Nom", null, "autre-" + UUID.randomUUID().toString().substring(0, 8), "x@exemple.test", "court", null), ip()))
                .isInstanceOf(InvalidEntityException.class)
                .satisfies(e -> assertThat(((InvalidEntityException) e).getErrors())
                        .anySatisfy(m -> assertThat(m).contains("8 caractères")));
        assertThatThrownBy(() -> inscriptionLibre.inscrire(new InscriptionLibreDto("Autre", "690000000", null,
                "Nom", null, premiere.identifiant(), "neuf" + UUID.randomUUID() + "@exemple.test", "motdepasse1", null), ip()))
                .isInstanceOf(InvalidEntityException.class)
                .hasMessageContaining("identifiant est déjà pris");
    }

    @Test
    void le_piege_a_robots_refuse_l_inscription() {
        InscriptionLibreDto s = saisie();
        assertThatThrownBy(() -> inscriptionLibre.inscrire(new InscriptionLibreDto(s.nomCommerce(), s.telephone(),
                s.ville(), s.nomGerant(), s.prenomGerant(), s.identifiant(), s.courriel(), s.motDePasse(),
                "http://spam.example"), ip()))
                .isInstanceOf(InvalidEntityException.class);
        assertThat(utilisateurRepository.existsByUsername(s.identifiant())).isFalse();
    }

    @Test
    void une_meme_adresse_ne_peut_inscrire_qu_un_nombre_limite_de_commerces_par_heure() {
        String ip = ip();
        for (int i = 0; i < InscriptionLibre.INSCRIPTIONS_PAR_HEURE; i++) {
            inscriptionLibre.inscrire(saisie(), ip);
        }
        assertThatThrownBy(() -> inscriptionLibre.inscrire(saisie(), ip))
                .isInstanceOf(AccesRefuseException.class)
                .satisfies(e -> assertThat(((AccesRefuseException) e).getStatut()).isEqualTo(429));
    }

    // --- configurer, pas vendre ---------------------------------------------------------------

    @Test
    void avant_activation_le_gerant_configure_mais_ne_vend_pas() throws Exception {
        InscriptionLibreDto s = saisie();
        mockMvc.perform(post(API + "/inscription").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(s)))
                .andExpect(status().isOk());
        String jeton = seConnecter(s.identifiant(), s.motDePasse());

        // Lire et configurer : ouvert.
        mockMvc.perform(get(API + "/ventes/all").header("Authorization", "Bearer " + jeton))
                .andExpect(status().isOk());
        mockMvc.perform(get(API + "/entreprises/mienne/abonnement").header("Authorization", "Bearer " + jeton))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("EN_ATTENTE"))
                .andExpect(jsonPath("$.activee").value(false));
        // Vendre : ferme, et dit pourquoi.
        mockMvc.perform(post(API + "/ventes/create").header("Authorization", "Bearer " + jeton)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("COMMERCE_EN_ATTENTE"));

        Long idEntreprise = utilisateurRepository.findUtilisateurByUsername(s.identifiant()).orElseThrow()
                .getEntreprise().getId();
        commeEditeur();
        abonnements.activer(idEntreprise);
        SecurityContextHolder.clearContext();

        // Active : la porte des ventes s'ouvre sans se reconnecter. Le corps vide est refuse par le
        // controleur, pas par la porte.
        int statut = mockMvc.perform(post(API + "/ventes/create").header("Authorization", "Bearer " + jeton)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andReturn().getResponse().getStatus();
        assertThat(statut).isNotEqualTo(403);
    }

    @Test
    void la_porte_ne_ferme_que_les_ecritures_des_gestes_de_vente() {
        assertThat(PorteDActivation.fermee(API + "/ventes/create", "")).isTrue();
        assertThat(PorteDActivation.fermee(API + "/commandes-fournisseurs/12/receptions", "")).isTrue();
        assertThat(PorteDActivation.fermee(API + "/mouvements/entree", "")).isTrue();
        assertThat(PorteDActivation.fermee(API + "/articles/import", "")).isFalse();
        assertThat(PorteDActivation.fermee(API + "/entreprises/mienne", "")).isFalse();
        assertThat(PorteDActivation.fermee(API + "/ventesX", "")).isFalse();
    }

    // --- l'echeance, la grace, les paiements ---------------------------------------------------

    @Test
    void les_statuts_suivent_l_activation_l_echeance_et_la_grace() {
        LocalDate j = LocalDate.of(2027, 6, 15);
        Entreprise e = new Entreprise();
        e.setAbonnementEcheance(j.plusDays(10));
        assertThat(e.statut(j)).isEqualTo(StatutAbonnement.ESSAI);
        e.setFormule(FormuleAbonnement.MENSUELLE);
        assertThat(e.statut(j)).isEqualTo(StatutAbonnement.ACTIF);

        e.setAbonnementEcheance(j.minusDays(3));
        assertThat(e.statut(j)).isEqualTo(StatutAbonnement.EN_RETARD);
        assertThat(e.accesOuvert(j)).isTrue();

        e.setAbonnementEcheance(j.minusDays(Entreprise.JOURS_DE_GRACE));
        assertThat(e.accesOuvert(j)).as("le dernier jour de grace est encore ouvert").isTrue();
        e.setAbonnementEcheance(j.minusDays(Entreprise.JOURS_DE_GRACE + 1));
        assertThat(e.accesOuvert(j)).isFalse();
        assertThat(e.statut(j)).isEqualTo(StatutAbonnement.ECHU);

        e.setActivee(false);
        assertThat(e.statut(j)).isEqualTo(StatutAbonnement.EN_ATTENTE);
        e.setSuspendue(true);
        assertThat(e.statut(j)).isEqualTo(StatutAbonnement.SUSPENDU);
    }

    @Test
    void un_paiement_reporte_l_echeance_depuis_l_echeance_tant_que_la_porte_est_ouverte() {
        Long id = inscriptionLibre.inscrire(saisie(), ip()).idEntreprise();
        LocalDate aujourdhui = LocalDate.now();
        Entreprise e = entrepriseRepository.findById(id).orElseThrow();
        e.setAbonnementEcheance(aujourdhui.minusDays(3)); // dans la grace
        e.setRappelEnvoye("x/retard");
        entrepriseRepository.save(e);

        commeEditeur();
        abonnements.enregistrerPaiement(id, new NouveauPaiementDto(FormuleAbonnement.MENSUELLE,
                new BigDecimal("10000"), MoyenPaiement.MOBILE_MONEY, "MP2612.1234", null));

        e = entrepriseRepository.findById(id).orElseThrow();
        assertThat(e.getAbonnementEcheance()).isEqualTo(aujourdhui.minusDays(3).plusMonths(1));
        assertThat(e.getFormule()).isEqualTo(FormuleAbonnement.MENSUELLE);
        assertThat(e.getRappelEnvoye()).isNull();
        assertThat(abonnements.paiements(id)).singleElement().satisfies(p -> {
            assertThat(p.echeanceAvant()).isEqualTo(aujourdhui.minusDays(3));
            assertThat(p.reference()).isEqualTo("MP2612.1234");
        });
    }

    @Test
    void apres_la_fermeture_le_paiement_repart_du_jour() {
        Long id = inscriptionLibre.inscrire(saisie(), ip()).idEntreprise();
        LocalDate aujourdhui = LocalDate.now();
        Entreprise e = entrepriseRepository.findById(id).orElseThrow();
        e.setAbonnementEcheance(aujourdhui.minusDays(40));
        entrepriseRepository.save(e);

        commeEditeur();
        abonnements.enregistrerPaiement(id, new NouveauPaiementDto(FormuleAbonnement.ANNUELLE,
                new BigDecimal("100000"), MoyenPaiement.VIREMENT, null, null));

        assertThat(entrepriseRepository.findById(id).orElseThrow().getAbonnementEcheance())
                .isEqualTo(aujourdhui.plusYears(1));
    }

    @Test
    void seul_l_editeur_active_et_encaisse() {
        Long id = inscriptionLibre.inscrire(saisie(), ip()).idEntreprise();
        assertThatThrownBy(() -> abonnements.activer(id))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        assertThatThrownBy(() -> abonnements.enregistrerPaiement(id, new NouveauPaiementDto(
                FormuleAbonnement.MENSUELLE, BigDecimal.TEN, MoyenPaiement.ESPECES, null, null)))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    }

    @Test
    void les_tarifs_reglees_par_l_editeur_sont_lus_par_qui_s_inscrit() throws Exception {
        commeEditeur();
        abonnements.modifierReglages(new ReglagesDto(new BigDecimal("10000"), new BigDecimal("100000"),
                "Orange Money : 690 00 00 00"));
        SecurityContextHolder.clearContext();

        mockMvc.perform(get(API + "/inscription/tarifs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.moisOfferts").value(12))
                .andExpect(jsonPath("$.prixMensuel").value(10000))
                .andExpect(jsonPath("$.prixAnnuel").value(100000));
    }

    // --- les rappels --------------------------------------------------------------------------

    @Test
    void un_rappel_par_palier_et_jamais_deux_fois() {
        Long id = inscriptionLibre.inscrire(saisie(), ip()).idEntreprise();
        Entreprise e = entrepriseRepository.findById(id).orElseThrow();
        e.setActivee(true);
        LocalDate aujourdhui = LocalDate.of(2027, 3, 1);
        e.setAbonnementEcheance(aujourdhui.plusDays(6));
        entrepriseRepository.save(e);

        rappels.envoyer(aujourdhui);
        assertThat(entrepriseRepository.findById(id).orElseThrow().getRappelEnvoye())
                .isEqualTo(aujourdhui.plusDays(6) + "/J7");

        // Le lendemain, meme palier : rien de plus. Le surlendemain de l'echeance : le retard.
        rappels.envoyer(aujourdhui.plusDays(1));
        assertThat(entrepriseRepository.findById(id).orElseThrow().getRappelEnvoye()).endsWith("/J7");
        rappels.envoyer(aujourdhui.plusDays(8));
        assertThat(entrepriseRepository.findById(id).orElseThrow().getRappelEnvoye()).endsWith("/retard");
        rappels.envoyer(aujourdhui.plusDays(6 + Entreprise.JOURS_DE_GRACE + 1));
        assertThat(entrepriseRepository.findById(id).orElseThrow().getRappelEnvoye()).endsWith("/ferme");
    }

    // --- la connexion d'un commerce ferme -----------------------------------------------------

    @Test
    void le_gerant_d_un_commerce_ferme_apprend_pourquoi_mais_pas_un_inconnu() throws Exception {
        InscriptionLibreDto s = saisie();
        Long id = inscriptionLibre.inscrire(s, ip()).idEntreprise();
        Entreprise e = entrepriseRepository.findById(id).orElseThrow();
        e.setActivee(true);
        e.setAbonnementEcheance(LocalDate.now().minusDays(Entreprise.JOURS_DE_GRACE + 2));
        entrepriseRepository.save(e);

        mockMvc.perform(post("/api/auth/signin").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + s.identifiant() + "\",\"password\":\"" + s.motDePasse() + "\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCES_FERME"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("a expiré")));

        mockMvc.perform(post("/api/auth/signin").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + s.identifiant() + "\",\"password\":\"mauvais-mot\"}"))
                .andExpect(status().isUnauthorized());
    }

    // --- outils -------------------------------------------------------------------------------

    private String seConnecter(String identifiant, String motDePasse) throws Exception {
        String corps = mockMvc.perform(post("/api/auth/signin").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + identifiant + "\",\"password\":\"" + motDePasse + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode reponse = json.readTree(corps);
        return reponse.get("token").asText();
    }

    private static InscriptionLibreDto saisie() {
        String suffixe = UUID.randomUUID().toString().substring(0, 8);
        return new InscriptionLibreDto("Boutique " + suffixe, "690 12 34 56", "Douala", "Ngo", "Aline",
                "gerant-" + suffixe, "gerant-" + suffixe + "@exemple.test", "motdepasse-solide", null);
    }

    /** Une adresse par test : la limite de cadence ne doit pas lier les tests entre eux. */
    private static String ip() {
        return "10.0." + (int) (Math.random() * 250) + "." + UUID.randomUUID().hashCode();
    }

    private static void commeEditeur() {
        UserDetailsImpl editeur = new UserDetailsImpl(1L, "editeur", "editeur@exemple.test", "x", null,
                List.of(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN")));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(editeur, null, editeur.getAuthorities()));
    }
}
