package com.jumpy.tech.gestionstock.gestiondestock.service;

import com.jumpy.tech.gestionstock.gestiondestock.AbstractIntegrationTest;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.ClotureDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.EncaissementDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.LigneBilletageDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.MouvementDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.OuvertureDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.RapportDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.ReglagesDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.SessionDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.ValidationDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.JournalDeCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.JournalDto;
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
import com.jumpy.tech.gestionstock.gestiondestock.entities.DestinationVersement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ERole;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.StatutSessionCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.entities.TypeMouvementCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.exception.AccesRefuseException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.EntityNotFoundException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Le cycle d'un tiroir : sorties et versements, cloture a l'aveugle, validation du gerant qui
 * constate l'ecart entre l'argent recu et ce que le systeme attendait.
 */
class CycleDeCaisseTest extends AbstractIntegrationTest {

    @Autowired
    private SessionsDeCaisse sessions;
    @Autowired
    private JournalDeCaisse journal;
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
    private Long caissier;
    private Long gerant;
    private Long administrateur;
    private Long idArticle;

    @BeforeEach
    void unCommerce() {
        idEntreprise = entrepriseService.save(EntrepriseDto.builder()
                .nom("Entreprise " + UUID.randomUUID())
                .registreCommerce("RC-" + UUID.randomUUID())
                .email("contact" + UUID.randomUUID() + "@exemple.test")
                .tel("690000000")
                .build()).getId();
        long base = ThreadLocalRandom.current().nextLong(1_000_000L, Long.MAX_VALUE / 2);
        caissier = base;
        gerant = base + 1;
        administrateur = base + 2;

        connecte(administrateur, ERole.ROLE_ADMIN);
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
                .quantite(new BigDecimal("1000")).build());
        connecte(caissier, ERole.ROLE_CAISSIER);
    }

    @AfterEach
    void oublierLUtilisateur() {
        SecurityContextHolder.clearContext();
    }

    private void connecte(Long idUtilisateur, ERole role) {
        UserDetailsImpl principal = new UserDetailsImpl(idUtilisateur, "compte" + idUtilisateur,
                "compte" + idUtilisateur + "@exemple.test", "x", idEntreprise,
                List.of(new SimpleGrantedAuthority(role.name())));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }

    private static LigneBilletageDto coupure(String valeur, int quantite) {
        return new LigneBilletageDto(new BigDecimal(valeur), quantite);
    }

    private static BigDecimal montant(String valeur) {
        return new BigDecimal(valeur);
    }

    private VenteDto uneVente() {
        return VenteDto.builder()
                .code("V-" + UUID.randomUUID())
                .ligneVente(List.of(LigneVenteDto.builder()
                        .article(ArticleDto.builder().Id(idArticle).build())
                        .quantite(BigDecimal.ONE)
                        .prixUnitaire(montant("5000"))
                        .build()))
                .build();
    }

    /** Une vente de 5 000, encaissee par le mode donne. */
    private void vendre(ModeReglement mode) {
        FactureDto facture = factureService.emettre(venteService.save(uneVente()).getId());
        factureService.regler(facture.getId(), ReglementDto.builder().montant(montant("5000")).mode(mode).build());
    }

    private SessionDto ouvrirAvec50000() {
        return sessions.ouvrir(OuvertureDto.builder()
                .billetage(List.of(coupure("10000", 4), coupure("5000", 2)))
                .build());
    }

    private MouvementDto sortie(String montant, ModeReglement mode) {
        return MouvementDto.builder().type(TypeMouvementCaisse.SORTIE).mode(mode)
                .montant(montant(montant)).motif("Transport de marchandise").categorie("Transport").build();
    }

    private MouvementDto versement(String montant, ModeReglement mode) {
        return MouvementDto.builder().type(TypeMouvementCaisse.VERSEMENT).mode(mode)
                .montant(montant(montant)).motif("Dépôt de midi").destination(DestinationVersement.BANQUE)
                .reference("BORD-001").build();
    }

    private ClotureDto clotureSansCheque(String especes) {
        return ClotureDto.builder().especes(montant(especes)).build();
    }

    // --- Le scenario complet ------------------------------------------------------------------

    @Test
    void le_rapport_dit_ce_qui_est_attendu_declare_recu_et_l_ecart_du_gerant() {
        SessionDto session = ouvrirAvec50000();
        vendre(ModeReglement.ESPECES);
        vendre(ModeReglement.ESPECES);
        vendre(ModeReglement.ESPECES);
        vendre(ModeReglement.CHEQUE);
        vendre(ModeReglement.MOBILE_MONEY);
        sessions.enregistrerMouvement(sortie("2000", ModeReglement.ESPECES));
        sessions.enregistrerMouvement(versement("40000", ModeReglement.ESPECES));

        // Fond 50 000 + ventes 15 000 - sortie 2 000 - versement 40 000 = 23 000 attendus.
        // Le caissier en trouve 22 500 ; le gerant en recoit 22 000.
        RapportDto cloture = sessions.cloturer(ClotureDto.builder()
                .billetage(List.of(coupure("10000", 2), coupure("2000", 1), coupure("500", 1)))
                .chequesNombre(1).chequesMontant(montant("5000"))
                .commentaire("RAS")
                .build());
        assertThat(cloture.getSession().getStatut()).isEqualTo(StatutSessionCaisse.CLOTUREE);
        assertThat(cloture.getEspeces().getDeclare()).isEqualByComparingTo("22500");

        connecte(gerant, ERole.ROLE_MANAGER);
        RapportDto rapport = sessions.valider(session.getId(), ValidationDto.builder()
                .billetage(List.of(coupure("10000", 2), coupure("2000", 1)))
                .chequesNombre(1).chequesMontant(montant("5000"))
                .observation("Billet de 500 manquant à la remise")
                .build());

        assertThat(rapport.getSession().getStatut()).isEqualTo(StatutSessionCaisse.VALIDEE);
        assertThat(rapport.getSession().getIdValidateur()).isEqualTo(gerant);
        assertThat(rapport.getEspeces().getFond()).isEqualByComparingTo("50000");
        assertThat(rapport.getEspeces().getEncaisse()).isEqualByComparingTo("15000");
        assertThat(rapport.getEspeces().getNombreEncaissements()).isEqualTo(3);
        assertThat(rapport.getEspeces().getSorties()).isEqualByComparingTo("2000");
        assertThat(rapport.getEspeces().getVersements()).isEqualByComparingTo("40000");
        assertThat(rapport.getEspeces().getAttendu()).isEqualByComparingTo("23000");
        assertThat(rapport.getEspeces().getDeclare()).isEqualByComparingTo("22500");
        assertThat(rapport.getEspeces().getRecu()).isEqualByComparingTo("22000");
        // L'ecart officiel : recu moins attendu.
        assertThat(rapport.getEspeces().getEcart()).isEqualByComparingTo("-1000");
        assertThat(rapport.getEspeces().getEcartCaissier()).isEqualByComparingTo("-500");
        assertThat(rapport.getEspeces().getEcartRemise()).isEqualByComparingTo("-500");

        assertThat(rapport.getCheques().getAttendu()).isEqualByComparingTo("5000");
        assertThat(rapport.getCheques().getNombreAttendu()).isEqualTo(1);
        assertThat(rapport.getCheques().getEcart()).isEqualByComparingTo("0");

        // Le mobile money est montre, sans ecart : il se rapproche du releve de l'operateur.
        assertThat(rapport.getAutres()).singleElement().satisfies(autre -> {
            assertThat(autre.getMode()).isEqualTo(ModeReglement.MOBILE_MONEY);
            assertThat(autre.getMontant()).isEqualByComparingTo("5000");
        });
        assertThat(rapport.getTotalEncaisse()).isEqualByComparingTo("25000");
        assertThat(rapport.getMouvements()).hasSize(2);
        assertThat(rapport.getBilletageReception()).hasSize(2);
        assertThat(rapport.getObservationValidation()).isEqualTo("Billet de 500 manquant à la remise");
        assertThat(rapport.getSession().getEcartEspeces()).isEqualByComparingTo("-1000");
    }

    // --- Les sorties et les versements --------------------------------------------------------

    @Test
    void un_versement_dit_ou_part_l_argent() {
        ouvrirAvec50000();

        assertThatThrownBy(() -> sessions.enregistrerMouvement(MouvementDto.builder()
                .type(TypeMouvementCaisse.VERSEMENT).mode(ModeReglement.ESPECES)
                .montant(montant("1000")).motif("Dépôt").build()))
                .isInstanceOf(InvalidEntityException.class)
                .hasMessageContaining("invalide");
    }

    @Test
    void une_sortie_sans_motif_est_refusee() {
        ouvrirAvec50000();

        assertThatThrownBy(() -> sessions.enregistrerMouvement(MouvementDto.builder()
                .type(TypeMouvementCaisse.SORTIE).mode(ModeReglement.ESPECES)
                .montant(montant("1000")).motif("  ").build()))
                .isInstanceOf(InvalidEntityException.class);
    }

    @Test
    void on_ne_sort_pas_plus_que_le_tiroir_ne_contient() {
        ouvrirAvec50000();
        vendre(ModeReglement.ESPECES);

        assertThatThrownBy(() -> sessions.enregistrerMouvement(versement("55001", ModeReglement.ESPECES)))
                .isInstanceOf(InvalidEntityException.class)
                .hasMessageContaining("ne contient pas autant")
                // Le refus ne trahit pas l'attendu au caissier, avant sa cloture a l'aveugle.
                .satisfies(e -> assertThat(String.join(" ", ((InvalidEntityException) e).getErrors()))
                        .doesNotContain("55").doesNotContain("000"));
        // Tout le contenu, en revanche, peut partir.
        assertThat(sessions.enregistrerMouvement(versement("55000", ModeReglement.ESPECES)).getId()).isNotNull();
    }

    @Test
    void les_especes_comptent_a_5_F_pres_dans_le_tiroir() {
        // 2 443,40 en especes : sans piece de 1 ni de 2 F, le client donne 2 445 F, et c'est ce que
        // le tiroir contient. Le mobile money, lui, garde son montant exact.
        SessionDto session = ouvrirAvec50000();
        FactureDto facture = factureService.emettre(venteService.save(uneVente()).getId());
        factureService.regler(facture.getId(), ReglementDto.builder()
                .montant(montant("2443.40")).mode(ModeReglement.ESPECES).build());
        factureService.regler(facture.getId(), ReglementDto.builder()
                .montant(montant("2556.60")).mode(ModeReglement.MOBILE_MONEY).build());

        sessions.cloturer(clotureSansCheque("52445"));
        connecte(gerant, ERole.ROLE_MANAGER);
        RapportDto rapport = sessions.valider(session.getId(), ValidationDto.builder()
                .billetage(List.of(coupure("10000", 5), coupure("2000", 1), coupure("200", 2),
                        coupure("25", 1), coupure("10", 2)))
                .build());

        assertThat(rapport.getEspeces().getEncaisse()).isEqualByComparingTo("2445");
        assertThat(rapport.getEspeces().getAttendu()).isEqualByComparingTo("52445");
        assertThat(rapport.getEspeces().getEcart()).isEqualByComparingTo("0");
        assertThat(rapport.getAutres()).singleElement()
                .satisfies(autre -> assertThat(autre.getMontant()).isEqualByComparingTo("2556.60"));
    }

    @Test
    void le_mobile_money_ne_sort_pas_du_tiroir() {
        ouvrirAvec50000();

        assertThatThrownBy(() -> sessions.enregistrerMouvement(sortie("1000", ModeReglement.MOBILE_MONEY)))
                .isInstanceOf(InvalidEntityException.class);
    }

    @Test
    void un_versement_de_cheques_les_retire_du_tiroir() {
        SessionDto session = ouvrirAvec50000();
        vendre(ModeReglement.CHEQUE);
        vendre(ModeReglement.CHEQUE);

        sessions.enregistrerMouvement(MouvementDto.builder().type(TypeMouvementCaisse.VERSEMENT)
                .mode(ModeReglement.CHEQUE).montant(montant("10000")).nombreCheques(2)
                .motif("Remise de chèques").destination(DestinationVersement.BANQUE).build());

        connecte(gerant, ERole.ROLE_MANAGER);
        RapportDto rapport = sessions.rapport(session.getId());
        assertThat(rapport.getCheques().getAttendu()).isEqualByComparingTo("0");
        assertThat(rapport.getCheques().getNombreAttendu()).isZero();
    }

    @Test
    void un_mouvement_saisi_par_erreur_se_reprend_tant_que_le_tiroir_est_ouvert() {
        SessionDto session = ouvrirAvec50000();
        MouvementDto erreur = sessions.enregistrerMouvement(sortie("3000", ModeReglement.ESPECES));

        sessions.supprimerMouvement(erreur.getId());

        connecte(gerant, ERole.ROLE_MANAGER);
        assertThat(sessions.rapport(session.getId()).getMouvements()).isEmpty();
    }

    @Test
    void sans_tiroir_ouvert_rien_ne_sort() {
        assertThatThrownBy(() -> sessions.enregistrerMouvement(sortie("1000", ModeReglement.ESPECES)))
                .isInstanceOf(InvalidEntityException.class)
                .hasMessageContaining("pas de caisse ouverte");
    }

    // --- La cloture a l'aveugle ---------------------------------------------------------------

    @Test
    void le_caissier_ne_voit_pas_l_attendu_de_son_tiroir_ouvert() {
        SessionDto session = ouvrirAvec50000();
        vendre(ModeReglement.ESPECES);

        RapportDto vuParLeCaissier = sessions.rapport(session.getId());
        assertThat(vuParLeCaissier.isAveugle()).isTrue();
        assertThat(vuParLeCaissier.getEspeces().getAttendu()).isNull();
        assertThat(vuParLeCaissier.getEspeces().getEncaisse()).isNull();
        assertThat(vuParLeCaissier.getTotalEncaisse()).isNull();
        // Le fond, il l'a compte lui-meme : il le voit.
        assertThat(vuParLeCaissier.getEspeces().getFond()).isEqualByComparingTo("50000");

        connecte(gerant, ERole.ROLE_MANAGER);
        RapportDto vuParLeGerant = sessions.rapport(session.getId());
        assertThat(vuParLeGerant.isAveugle()).isFalse();
        assertThat(vuParLeGerant.getEspeces().getAttendu()).isEqualByComparingTo("55000");
    }

    @Test
    void une_fois_cloture_le_caissier_voit_son_ecart() {
        ouvrirAvec50000();
        vendre(ModeReglement.ESPECES);

        RapportDto rapport = sessions.cloturer(clotureSansCheque("54000"));

        assertThat(rapport.isAveugle()).isFalse();
        assertThat(rapport.getEspeces().getAttendu()).isEqualByComparingTo("55000");
        assertThat(rapport.getEspeces().getEcartCaissier()).isEqualByComparingTo("-1000");
        assertThat(sessions.maSessionOuverte()).isEmpty();
    }

    @Test
    void des_cheques_se_declarent_avec_leur_nombre_et_leur_montant() {
        ouvrirAvec50000();

        assertThatThrownBy(() -> sessions.cloturer(ClotureDto.builder().especes(montant("50000"))
                .chequesNombre(2).build()))
                .isInstanceOf(InvalidEntityException.class)
                .hasMessageContaining("vont ensemble");
    }

    // --- La validation du gerant --------------------------------------------------------------

    @Test
    void un_ecart_sans_observation_est_refuse() {
        SessionDto session = ouvrirAvec50000();
        sessions.cloturer(clotureSansCheque("50000"));

        connecte(gerant, ERole.ROLE_MANAGER);
        assertThatThrownBy(() -> sessions.valider(session.getId(),
                ValidationDto.builder().especes(montant("49000")).build()))
                .isInstanceOf(InvalidEntityException.class)
                .hasMessageContaining("écart se justifie");
    }

    @Test
    void sans_ecart_l_observation_est_facultative() {
        SessionDto session = ouvrirAvec50000();
        sessions.cloturer(clotureSansCheque("50000"));

        connecte(gerant, ERole.ROLE_MANAGER);
        RapportDto rapport = sessions.valider(session.getId(),
                ValidationDto.builder().especes(montant("50000")).build());

        assertThat(rapport.getEspeces().getEcart()).isEqualByComparingTo("0");
    }

    @Test
    void une_caisse_ouverte_ne_se_valide_pas() {
        SessionDto session = ouvrirAvec50000();

        connecte(gerant, ERole.ROLE_MANAGER);
        assertThatThrownBy(() -> sessions.valider(session.getId(),
                ValidationDto.builder().especes(montant("50000")).build()))
                .isInstanceOf(InvalidEntityException.class)
                .hasMessageContaining("encore ouverte");
    }

    @Test
    void une_caisse_ne_se_valide_qu_une_fois() {
        SessionDto session = ouvrirAvec50000();
        sessions.cloturer(clotureSansCheque("50000"));
        connecte(gerant, ERole.ROLE_MANAGER);
        sessions.valider(session.getId(), ValidationDto.builder().especes(montant("50000")).build());

        assertThatThrownBy(() -> sessions.valider(session.getId(),
                ValidationDto.builder().especes(montant("50000")).build()))
                .isInstanceOf(InvalidEntityException.class)
                .hasMessageContaining("déjà validée");
    }

    @Test
    void personne_ne_valide_sa_propre_caisse() {
        connecte(gerant, ERole.ROLE_MANAGER);
        SessionDto session = ouvrirAvec50000();
        sessions.cloturer(clotureSansCheque("50000"));

        assertThatThrownBy(() -> sessions.valider(session.getId(),
                ValidationDto.builder().especes(montant("50000")).build()))
                .isInstanceOf(InvalidEntityException.class)
                .hasMessageContaining("propre caisse");
    }

    @Test
    void un_caissier_ne_valide_pas() {
        SessionDto session = ouvrirAvec50000();
        sessions.cloturer(clotureSansCheque("50000"));

        connecte(caissier + 10, ERole.ROLE_CAISSIER);
        assertThatThrownBy(() -> sessions.valider(session.getId(),
                ValidationDto.builder().especes(montant("50000")).build()))
                .isInstanceOf(AccesRefuseException.class);
    }

    @Test
    void une_vente_hors_ligne_arrivee_apres_la_validation_ne_reecrit_pas_le_rapport() {
        SessionDto session = ouvrirAvec50000();
        Instant pendantLaSession = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        sessions.cloturer(clotureSansCheque("50000"));
        connecte(gerant, ERole.ROLE_MANAGER);
        sessions.valider(session.getId(), ValidationDto.builder().especes(montant("50000")).build());

        // Le poste du caissier envoie enfin une vente faite pendant que le tiroir etait ouvert.
        connecte(caissier, ERole.ROLE_CAISSIER);
        VenteDto horsLigne = uneVente();
        horsLigne.setReferenceClient(UUID.randomUUID().toString());
        horsLigne.setDatevente(pendantLaSession);
        horsLigne.setEncaissement(ReglementDto.builder().montant(montant("5000")).mode(ModeReglement.ESPECES).build());
        venteService.synchroniser(horsLigne);

        connecte(gerant, ERole.ROLE_MANAGER);
        RapportDto rapport = sessions.rapport(session.getId());
        // L'attendu signe ne bouge pas ; l'argent arrive apres est montre a part.
        assertThat(rapport.getEspeces().getAttendu()).isEqualByComparingTo("50000");
        assertThat(rapport.getEspeces().getEcart()).isEqualByComparingTo("0");
        assertThat(rapport.getEncaisseApresValidation()).isEqualByComparingTo("5000");
        assertThat(rapport.getNombreApresValidation()).isEqualTo(1);
    }

    // --- Les lectures -------------------------------------------------------------------------

    @Test
    void un_caissier_ne_lit_que_ses_tiroirs() {
        SessionDto sienne = ouvrirAvec50000();

        connecte(caissier + 10, ERole.ROLE_CAISSIER);
        SessionDto autre = ouvrirAvec50000();
        assertThatThrownBy(() -> sessions.rapport(sienne.getId()))
                .isInstanceOf(EntityNotFoundException.class);
        // Meme en demandant ceux d'un autre, il ne recoit que les siens.
        assertThat(sessions.rechercher(null, null, caissier, PageRequest.of(0, 20)).getContent())
                .extracting(SessionDto::getId).containsExactly(autre.getId());

        connecte(gerant, ERole.ROLE_MANAGER);
        assertThat(sessions.rechercher(StatutSessionCaisse.OUVERTE, null, null, PageRequest.of(0, 20)).getContent())
                .extracting(SessionDto::getId).containsExactlyInAnyOrder(sienne.getId(), autre.getId());
    }

    // --- Les reglages et le blocage -----------------------------------------------------------

    @Test
    void seul_l_administrateur_regle_la_caisse() {
        connecte(gerant, ERole.ROLE_MANAGER);
        assertThatThrownBy(() -> sessions.modifierReglages(new ReglagesDto(true, BigDecimal.ZERO)))
                .isInstanceOf(AccesRefuseException.class);

        connecte(administrateur, ERole.ROLE_ADMIN);
        ReglagesDto reglages = sessions.modifierReglages(new ReglagesDto(true, montant("500")));
        assertThat(reglages.getCaisseObligatoire()).isTrue();
        assertThat(reglages.getSeuilEcart()).isEqualByComparingTo("500");
    }

    @Test
    void par_defaut_on_ne_vend_pas_sans_caisse_ouverte() {
        assertThat(sessions.reglages().getCaisseObligatoire()).isTrue();
        assertThatThrownBy(() -> venteService.save(uneVente()))
                .isInstanceOf(InvalidEntityException.class)
                .hasMessageContaining("Ouvrez votre caisse");
    }

    @Test
    void desactivee_par_l_administrateur_on_vend_sans_caisse_ouverte() {
        connecte(administrateur, ERole.ROLE_ADMIN);
        sessions.modifierReglages(new ReglagesDto(false, null));
        connecte(caissier, ERole.ROLE_CAISSIER);
        vendre(ModeReglement.ESPECES);
    }

    @Test
    void le_gerant_non_plus_ne_vend_pas_sans_tiroir_ouvert() {
        connecte(gerant, ERole.ROLE_MANAGER);
        assertThatThrownBy(() -> venteService.save(uneVente()))
                .isInstanceOf(InvalidEntityException.class)
                .hasMessageContaining("Ouvrez votre caisse");

        ouvrirAvec50000();
        vendre(ModeReglement.ESPECES);
    }

    @Test
    void le_caissier_voit_ses_ventes_une_par_une() {
        ouvrirAvec50000();
        vendre(ModeReglement.ESPECES);
        vendre(ModeReglement.MOBILE_MONEY);

        assertThat(sessions.mesEncaissements())
                .hasSize(2)
                .allSatisfy(e -> {
                    assertThat(e.getNumeroFacture()).isNotBlank();
                    assertThat(e.getMontant()).isEqualByComparingTo("5000");
                })
                .extracting(EncaissementDto::getMode)
                .containsExactlyInAnyOrder(ModeReglement.ESPECES, ModeReglement.MOBILE_MONEY);

        // Un autre caissier, sans tiroir, ne voit rien.
        connecte(caissier + 10, ERole.ROLE_CAISSIER);
        assertThat(sessions.mesEncaissements()).isEmpty();
    }

    @Test
    void quand_la_caisse_est_obligatoire_on_ne_vend_pas_sans_tiroir_ouvert() {
        connecte(administrateur, ERole.ROLE_ADMIN);
        sessions.modifierReglages(new ReglagesDto(true, null));
        connecte(caissier, ERole.ROLE_CAISSIER);

        assertThatThrownBy(() -> venteService.save(uneVente()))
                .isInstanceOf(InvalidEntityException.class)
                .hasMessageContaining("Ouvrez votre caisse");

        ouvrirAvec50000();
        vendre(ModeReglement.ESPECES);
    }

    @Test
    void quand_la_caisse_est_obligatoire_le_bureau_enregistre_encore_un_virement() {
        // Une vente faite avec un tiroir ouvert, dont le solde arrive par virement au bureau.
        ouvrirAvec50000();
        FactureDto facture = factureService.emettre(venteService.save(uneVente()).getId());

        connecte(administrateur, ERole.ROLE_ADMIN);
        sessions.modifierReglages(new ReglagesDto(true, null));

        assertThatThrownBy(() -> factureService.regler(facture.getId(),
                ReglementDto.builder().montant(montant("1000")).mode(ModeReglement.ESPECES).build()))
                .isInstanceOf(InvalidEntityException.class)
                .hasMessageContaining("Ouvrez votre caisse");
        ReglementDto virement = factureService.regler(facture.getId(),
                ReglementDto.builder().montant(montant("5000")).mode(ModeReglement.VIREMENT).build());
        assertThat(virement.getIdSessionCaisse()).isNull();
    }

    @Test
    void quand_la_caisse_est_obligatoire_une_vente_hors_ligne_passe_quand_meme() {
        connecte(administrateur, ERole.ROLE_ADMIN);
        sessions.modifierReglages(new ReglagesDto(true, null));
        connecte(caissier, ERole.ROLE_CAISSIER);

        VenteDto horsLigne = uneVente();
        horsLigne.setReferenceClient(UUID.randomUUID().toString());
        horsLigne.setDatevente(Instant.now().minus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MILLIS));
        horsLigne.setEncaissement(ReglementDto.builder().montant(montant("5000")).mode(ModeReglement.ESPECES).build());

        assertThat(venteService.synchroniser(horsLigne).getId()).isNotNull();
    }

    // --- La cloture par le gerant -------------------------------------------------------------

    @Test
    void le_gerant_ferme_le_tiroir_d_un_caissier_parti() {
        SessionDto session = ouvrirAvec50000();
        vendre(ModeReglement.ESPECES);

        connecte(gerant, ERole.ROLE_MANAGER);
        RapportDto rapport = sessions.cloturerALaPlace(session.getId(), ClotureDto.builder()
                .especes(montant("55000")).commentaire("Parti à 18 h").build());

        assertThat(rapport.getSession().getStatut()).isEqualTo(StatutSessionCaisse.CLOTUREE);
        assertThat(rapport.getCommentaireCloture()).startsWith("Clôturée par").endsWith("Parti à 18 h");
        // Le caissier peut rouvrir le lendemain.
        connecte(caissier, ERole.ROLE_CAISSIER);
        assertThat(ouvrirAvec50000().getId()).isNotEqualTo(session.getId());
    }

    @Test
    void un_caissier_ne_ferme_pas_le_tiroir_d_un_autre() {
        SessionDto session = ouvrirAvec50000();

        connecte(caissier + 10, ERole.ROLE_CAISSIER);
        assertThatThrownBy(() -> sessions.cloturerALaPlace(session.getId(), clotureSansCheque("50000")))
                .isInstanceOf(AccesRefuseException.class);
    }

    // --- Le journal du jour -------------------------------------------------------------------

    @Test
    void le_journal_du_jour_additionne_les_tiroirs_et_ce_qui_est_entre_sans() {
        // Premier tiroir : valide, avec un manque de 1 000.
        SessionDto premier = ouvrirAvec50000();
        vendre(ModeReglement.ESPECES);
        vendre(ModeReglement.MOBILE_MONEY);
        sessions.cloturer(clotureSansCheque("55000"));
        connecte(gerant, ERole.ROLE_MANAGER);
        sessions.valider(premier.getId(), ValidationDto.builder().especes(montant("54000"))
                .observation("Erreur de rendu").build());

        // Second tiroir : encore ouvert.
        connecte(caissier + 10, ERole.ROLE_CAISSIER);
        sessions.ouvrir(OuvertureDto.builder().fond(montant("20000")).build());
        vendre(ModeReglement.CHEQUE);

        // Une vente au comptoir, reglee au bureau, sans tiroir : un virement.
        FactureDto facture = factureService.emettre(venteService.save(uneVente()).getId());
        connecte(administrateur, ERole.ROLE_ADMIN);
        factureService.regler(facture.getId(),
                ReglementDto.builder().montant(montant("5000")).mode(ModeReglement.VIREMENT).build());

        connecte(gerant, ERole.ROLE_MANAGER);
        JournalDto jour = journal.journal(null, null);

        assertThat(jour.getNombreSessions()).isEqualTo(2);
        assertThat(jour.getNombreNonValidees()).isEqualTo(1);
        assertThat(jour.getTotalEspeces().getFond()).isEqualByComparingTo("70000");
        assertThat(jour.getTotalEspeces().getEncaisse()).isEqualByComparingTo("5000");
        assertThat(jour.getTotalEspeces().getAttendu()).isEqualByComparingTo("75000");
        assertThat(jour.getTotalEspeces().getRecu()).isEqualByComparingTo("54000");
        assertThat(jour.getTotalEspeces().getEcart()).isEqualByComparingTo("-1000");
        assertThat(jour.getTotalCheques().getEncaisse()).isEqualByComparingTo("5000");
        assertThat(jour.getAutres()).singleElement()
                .satisfies(a -> assertThat(a.getMode()).isEqualTo(ModeReglement.MOBILE_MONEY));
        assertThat(jour.getHorsSession()).singleElement().satisfies(h -> {
            assertThat(h.getMode()).isEqualTo(ModeReglement.VIREMENT);
            assertThat(h.getMontant()).isEqualByComparingTo("5000");
        });
        // Especes, cheque, mobile money dans les tiroirs, virement au bureau.
        assertThat(jour.getTotalEncaisse()).isEqualByComparingTo("20000");
    }

    @Test
    void le_journal_ne_compte_pas_les_tiroirs_d_un_autre_jour() {
        ouvrirAvec50000();

        connecte(gerant, ERole.ROLE_MANAGER);
        JournalDto hier = journal.journal(java.time.LocalDate.now(java.time.ZoneId.of("Africa/Douala")).minusDays(1), null);

        assertThat(hier.getNombreSessions()).isZero();
        assertThat(hier.getTotalEncaisse()).isEqualByComparingTo("0");
    }

    @Test
    void le_caissier_ne_lit_pas_le_journal() {
        assertThatThrownBy(() -> journal.journal(null, null)).isInstanceOf(AccesRefuseException.class);
    }

    @Test
    void le_gerant_qui_tient_une_caisse_lit_quand_meme_le_journal_complet() {
        connecte(gerant, ERole.ROLE_MANAGER);
        ouvrirAvec50000();
        vendre(ModeReglement.ESPECES);

        JournalDto jour = journal.journal(null, null);

        assertThat(jour.getTotalEspeces().getAttendu()).isEqualByComparingTo("55000");
        assertThat(jour.getTotalEncaisse()).isEqualByComparingTo("5000");
    }
}
