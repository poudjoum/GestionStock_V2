package com.jumpy.tech.gestionstock.gestiondestock.service;

import com.jumpy.tech.gestionstock.gestiondestock.AbstractIntegrationTest;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.LigneBilletageDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.OuvertureDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.SessionDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionsDeCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.config.security.service.UserDetailsImpl;
import com.jumpy.tech.gestionstock.gestiondestock.dto.ArticleDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.CategoryDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.EntrepriseDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.FactureDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.LigneVenteDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.MvtStkDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.ReglementDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.VenteDto;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ERole;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.SessionCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.entities.StatutSessionCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import com.jumpy.tech.gestionstock.gestiondestock.repository.SessionCaisseRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Les tiroirs de caisse : l'ouverture avec son billetage, et chaque encaissement range dans le
 * tiroir ou l'argent est entre.
 */
class SessionsDeCaisseTest extends AbstractIntegrationTest {

    @Autowired
    private SessionsDeCaisse sessions;
    @Autowired
    private SessionCaisseRepository sessionRepository;
    @Autowired
    private FactureService factureService;
    @Autowired
    private VenteService venteService;
    @Autowired
    private ArticleService articleService;
    @Autowired
    private CategoryService categoryService;
    @Autowired
    private EntrepriseService entrepriseService;
    @Autowired
    private MvtStkService mvtStkService;

    private Long idEntreprise;
    /** Un identifiant de caissier propre a chaque test : un tiroir ouvert ne gene pas le suivant. */
    private Long caissier;
    private Long idArticle;

    @BeforeEach
    void uneEntrepriseEtUnArticle() {
        idEntreprise = sansCaisseObligatoire(entrepriseService.save(EntrepriseDto.builder()
                .nom("Entreprise " + UUID.randomUUID())
                .registreCommerce("RC-" + UUID.randomUUID())
                .email("contact" + UUID.randomUUID() + "@exemple.test")
                .tel("690000000")
                .build())).getId();
        caissier = ThreadLocalRandom.current().nextLong(1_000_000L, Long.MAX_VALUE);
        connecte(caissier);

        CategoryDto category = categoryService.save(CategoryDto.builder()
                .codeCategorie("CAT-" + UUID.randomUUID()).designation("Divers").build());
        idArticle = articleService.save(ArticleDto.builder()
                .codeArticle("ART-" + UUID.randomUUID())
                .designation("Article")
                .prixUnitaireHt(new BigDecimal("5000"))
                .tauxTva(BigDecimal.ZERO)
                .category(category)
                .build()).getId();
        mvtStkService.entreeStock(MvtStkDto.builder()
                .article(ArticleDto.builder().Id(idArticle).build())
                .quantite(new BigDecimal("100")).build());
    }

    @AfterEach
    void oublierLUtilisateur() {
        SecurityContextHolder.clearContext();
    }

    private void connecte(Long idUtilisateur) {
        UserDetailsImpl principal = new UserDetailsImpl(idUtilisateur, "caissier" + idUtilisateur,
                "caissier" + idUtilisateur + "@exemple.test", "x", idEntreprise,
                List.of(new SimpleGrantedAuthority(ERole.ROLE_CAISSIER.name())));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }

    private static LigneBilletageDto coupure(String valeur, int quantite) {
        return new LigneBilletageDto(new BigDecimal(valeur), quantite);
    }

    private VenteDto vente(Instant quand) {
        VenteDto.VenteDtoBuilder vente = VenteDto.builder()
                .code("V-" + UUID.randomUUID())
                .ligneVente(List.of(LigneVenteDto.builder()
                        .article(ArticleDto.builder().Id(idArticle).build())
                        .quantite(BigDecimal.ONE)
                        .prixUnitaire(new BigDecimal("5000"))
                        .build()));
        if (quand != null) {
            vente.referenceClient(UUID.randomUUID().toString()).datevente(quand)
                    .encaissement(ReglementDto.builder()
                            .montant(new BigDecimal("5000")).mode(ModeReglement.ESPECES).build());
        }
        return vente.build();
    }

    private ReglementDto encaisserAuComptoir() {
        FactureDto facture = factureService.emettre(venteService.save(vente(null)).getId());
        return factureService.regler(facture.getId(), ReglementDto.builder()
                .montant(new BigDecimal("5000")).mode(ModeReglement.ESPECES).build());
    }

    private ReglementDto encaissementDeLaVenteSynchronisee(Instant quand) {
        VenteDto vente = venteService.synchroniser(vente(quand));
        FactureDto facture = factureService.findByVente(vente.getId());
        return factureService.reglements(facture.getId()).get(0);
    }

    // --- L'ouverture --------------------------------------------------------------------------

    @Test
    void le_fond_d_ouverture_est_le_total_du_billetage() {
        SessionDto session = sessions.ouvrir(OuvertureDto.builder()
                .billetage(List.of(coupure("10000", 3), coupure("500", 4), coupure("100", 0)))
                .build());

        assertThat(session.getStatut()).isEqualTo(StatutSessionCaisse.OUVERTE);
        assertThat(session.getIdCaissier()).isEqualTo(caissier);
        assertThat(session.getFondOuverture()).isEqualByComparingTo("32000");
        // La coupure comptee a zero n'est pas gardee ; les autres, des grosses aux petites.
        assertThat(session.getBilletageOuverture())
                .extracting(l -> l.getCoupure().stripTrailingZeros().toPlainString())
                .containsExactly("10000", "500");
        assertThat(sessions.maSessionOuverte()).map(SessionDto::getId).contains(session.getId());
    }

    @Test
    void un_tiroir_vide_s_ouvre_avec_un_fond_sans_billetage() {
        SessionDto session = sessions.ouvrir(OuvertureDto.builder().fond(BigDecimal.ZERO).build());

        assertThat(session.getFondOuverture()).isEqualByComparingTo("0");
        assertThat(session.getBilletageOuverture()).isEmpty();
    }

    @Test
    void un_fond_qui_contredit_le_billetage_est_refuse() {
        assertThatThrownBy(() -> sessions.ouvrir(OuvertureDto.builder()
                .fond(new BigDecimal("50000"))
                .billetage(List.of(coupure("10000", 4)))
                .build()))
                .isInstanceOf(InvalidEntityException.class)
                .hasMessageContaining("ne correspond pas au billetage");
        assertThat(sessions.maSessionOuverte()).isEmpty();
    }

    @Test
    void une_coupure_comptee_deux_fois_est_refusee() {
        assertThatThrownBy(() -> sessions.ouvrir(OuvertureDto.builder()
                .billetage(List.of(coupure("5000", 1), coupure("5000.00", 2)))
                .build()))
                .isInstanceOf(InvalidEntityException.class)
                .hasMessageContaining("billetage est invalide");
    }

    @Test
    void sans_fond_ni_billetage_l_ouverture_est_refusee() {
        assertThatThrownBy(() -> sessions.ouvrir(OuvertureDto.builder().build()))
                .isInstanceOf(InvalidEntityException.class)
                .hasMessageContaining("fond de caisse");
    }

    @Test
    void un_caissier_n_a_qu_un_tiroir_ouvert_a_la_fois() {
        sessions.ouvrir(OuvertureDto.builder().fond(new BigDecimal("10000")).build());

        assertThatThrownBy(() -> sessions.ouvrir(OuvertureDto.builder().fond(BigDecimal.ZERO).build()))
                .isInstanceOf(InvalidEntityException.class)
                .hasMessageContaining("déjà une caisse ouverte");
    }

    // --- Le rattachement des encaissements ----------------------------------------------------

    @Test
    void l_encaissement_tombe_dans_le_tiroir_ouvert_de_celui_qui_encaisse() {
        SessionDto session = sessions.ouvrir(OuvertureDto.builder().fond(BigDecimal.ZERO).build());

        ReglementDto reglement = encaisserAuComptoir();

        assertThat(reglement.getIdSessionCaisse()).isEqualTo(session.getId());
        assertThat(reglement.getIdCaissier()).isEqualTo(caissier);
    }

    @Test
    void sans_tiroir_ouvert_l_encaissement_reste_hors_session() {
        ReglementDto reglement = encaisserAuComptoir();

        assertThat(reglement.getIdSessionCaisse()).isNull();
        assertThat(reglement.getIdCaissier()).isEqualTo(caissier);
    }

    @Test
    void le_tiroir_d_un_collegue_ne_recoit_pas_mes_encaissements() {
        sessions.ouvrir(OuvertureDto.builder().fond(BigDecimal.ZERO).build());

        Long collegue = caissier + 1;
        connecte(collegue);
        ReglementDto reglement = encaisserAuComptoir();

        assertThat(reglement.getIdSessionCaisse()).isNull();
        assertThat(reglement.getIdCaissier()).isEqualTo(collegue);
    }

    @Test
    void une_vente_hors_ligne_retrouve_le_tiroir_ouvert_a_son_heure_meme_ferme_depuis() {
        // Un tiroir ouvert ce matin, ferme il y a une heure.
        SessionDto ouverte = sessions.ouvrir(OuvertureDto.builder().fond(BigDecimal.ZERO).build());
        SessionCaisse session = sessionRepository.findById(ouverte.getId()).orElseThrow();
        session.setOuverteLe(Instant.now().minus(Duration.ofHours(6)));
        session.setStatut(StatutSessionCaisse.CLOTUREE);
        session.setClotureeLe(Instant.now().minus(Duration.ofHours(1)));
        session.setEspecesDeclarees(BigDecimal.ZERO);
        sessionRepository.save(session);

        // La vente a eu lieu il y a trois heures, et n'arrive que maintenant.
        Instant ilYATroisHeures = Instant.now().minus(Duration.ofHours(3)).truncatedTo(ChronoUnit.MILLIS);
        ReglementDto reglement = encaissementDeLaVenteSynchronisee(ilYATroisHeures);

        assertThat(reglement.getIdSessionCaisse()).isEqualTo(session.getId());
        assertThat(reglement.getIdCaissier()).isEqualTo(caissier);
    }

    @Test
    void une_vente_hors_ligne_faite_apres_la_cloture_n_entre_pas_dans_le_tiroir_ferme() {
        SessionDto ouverte = sessions.ouvrir(OuvertureDto.builder().fond(BigDecimal.ZERO).build());
        SessionCaisse session = sessionRepository.findById(ouverte.getId()).orElseThrow();
        session.setOuverteLe(Instant.now().minus(Duration.ofHours(6)));
        session.setStatut(StatutSessionCaisse.CLOTUREE);
        session.setClotureeLe(Instant.now().minus(Duration.ofHours(4)));
        session.setEspecesDeclarees(BigDecimal.ZERO);
        sessionRepository.save(session);

        ReglementDto reglement = encaissementDeLaVenteSynchronisee(
                Instant.now().minus(Duration.ofHours(2)).truncatedTo(ChronoUnit.MILLIS));

        assertThat(reglement.getIdSessionCaisse()).isNull();
    }
}
