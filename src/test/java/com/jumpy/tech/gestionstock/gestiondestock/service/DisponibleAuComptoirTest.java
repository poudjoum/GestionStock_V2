package com.jumpy.tech.gestionstock.gestiondestock.service;

import com.jumpy.tech.gestionstock.gestiondestock.AbstractIntegrationTest;
import com.jumpy.tech.gestionstock.gestiondestock.config.security.service.UserDetailsImpl;
import com.jumpy.tech.gestionstock.gestiondestock.dto.ArticleDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.CategoryDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.ClientDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.CommandeClientDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.DisponibleDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.EntrepriseDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.LigneCommandeClientDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.LigneVenteDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.MvtStkDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.VenteDto;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ERole;
import com.jumpy.tech.gestionstock.gestiondestock.entities.EtatCommande;
import com.jumpy.tech.gestionstock.gestiondestock.entities.MotifMvtStk;
import com.jumpy.tech.gestionstock.gestiondestock.entities.TypeDate;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Ce que le comptoir annonce doit etre ce que la vente accepte : une unite de plus est refusee, la
 * quantite annoncee passe.
 */
class DisponibleAuComptoirTest extends AbstractIntegrationTest {

    @Autowired
    private EntrepriseService entrepriseService;
    @Autowired
    private CategoryService categoryService;
    @Autowired
    private ArticleService articleService;
    @Autowired
    private MvtStkService mvtStkService;
    @Autowired
    private VenteService venteService;
    @Autowired
    private ClientService clientService;
    @Autowired
    private CommandeClientService commandeClientService;

    private Long idEntreprise;
    private CategoryDto category;
    private Long idArticle;
    private ClientDto client;

    @BeforeEach
    void unMagasin() {
        idEntreprise = sansCaisseObligatoire(entrepriseService.save(EntrepriseDto.builder()
                .nom("Quincaillerie " + UUID.randomUUID())
                .registreCommerce("RC-" + UUID.randomUUID())
                .email("contact" + UUID.randomUUID() + "@exemple.test")
                .tel("690000000")
                .build())).getId();
        UserDetailsImpl principal = new UserDetailsImpl(1L, "gerant", "g@exemple.test", "x", idEntreprise,
                List.of(new SimpleGrantedAuthority(ERole.ROLE_ADMIN.name())));
        principal.setIdsSites(Set.of());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));

        category = categoryService.save(CategoryDto.builder()
                .codeCategorie("CAT-" + UUID.randomUUID()).designation("Ciment").build());
        idArticle = article("Ciment 50 kg", "5000");
        entrer(idArticle, "10");
        client = clientService.save(ClientDto.builder().nom("Mbarga").prenoms("Paul")
                .mail("paul" + UUID.randomUUID() + "@exemple.test").numTel("690000009").build());
    }

    @AfterEach
    void oublier() {
        SecurityContextHolder.clearContext();
    }

    private Long article(String designation, String prix) {
        return articleService.save(ArticleDto.builder()
                .codeArticle("ART-" + UUID.randomUUID()).designation(designation)
                .prixUnitaireHt(new BigDecimal(prix)).category(category).build()).getId();
    }

    private void entrer(Long id, String quantite) {
        mvtStkService.entreeStock(MvtStkDto.builder().article(ArticleDto.builder().Id(id).build())
                .quantite(new BigDecimal(quantite)).build());
    }

    private VenteDto vendre(Long id, String quantite) {
        return venteService.save(VenteDto.builder()
                .code("V-" + UUID.randomUUID())
                .ligneVente(List.of(LigneVenteDto.builder()
                        .article(ArticleDto.builder().Id(id).build())
                        .quantite(new BigDecimal(quantite)).build()))
                .build());
    }

    private CommandeClientDto commander(String quantite) {
        CommandeClientDto commande = commandeClientService.save(CommandeClientDto.builder()
                .code("CC-" + UUID.randomUUID()).client(client)
                .ligneCmndeClients(List.of(LigneCommandeClientDto.builder()
                        .article(ArticleDto.builder().Id(idArticle).build())
                        .quantite(new BigDecimal(quantite)).build()))
                .build());
        return commandeClientService.mettreAJourEtat(commande.getId(), EtatCommande.VALIDEE);
    }

    private BigDecimal disponible(Long id) {
        return mvtStkService.disponiblesAuComptoir().stream().filter(d -> d.idArticle().equals(id))
                .map(DisponibleDto::quantite).findFirst().orElse(null);
    }

    /** La quantite annoncee se vend, et pas une de plus. */
    private void seVendExactement(Long id, int quantite) {
        assertThat(disponible(id)).isEqualByComparingTo(String.valueOf(quantite));
        assertThatThrownBy(() -> vendre(id, String.valueOf(quantite + 1))).isInstanceOf(InvalidEntityException.class);
        vendre(id, String.valueOf(quantite));
        assertThat(disponible(id)).isEqualByComparingTo("0");
    }

    private Long articleSuivi(TypeDate type) {
        return articleService.save(ArticleDto.builder()
                .codeArticle("ART-" + UUID.randomUUID()).designation("Yaourt")
                .prixUnitaireHt(new BigDecimal("500")).category(category)
                .suiviLot(true).typeDate(type).build()).getId();
    }

    private void entrerLot(Long id, String quantite, String numero, LocalDate date) {
        mvtStkService.entreeStock(MvtStkDto.builder().article(ArticleDto.builder().Id(id).build())
                .quantite(new BigDecimal(quantite)).motif(MotifMvtStk.SAISIE_MANUELLE)
                .numeroLot(numero).datePeremption(date).build());
    }

    @Test
    void tout_le_stock_se_vend_quand_rien_ne_le_retient() {
        seVendExactement(idArticle, 10);
    }

    @Test
    void ce_qu_une_commande_retient_n_est_pas_annonce() {
        commander("6");
        seVendExactement(idArticle, 4);
    }

    @Test
    void un_lot_a_date_limite_depassee_n_est_pas_annonce() {
        Long yaourt = articleSuivi(TypeDate.DLC);
        entrerLot(yaourt, "5", "VIEUX", LocalDate.now().minusDays(3));
        entrerLot(yaourt, "2", "BON", LocalDate.now().plusDays(30));
        seVendExactement(yaourt, 2);
    }

    @Test
    void un_lot_dluo_depasse_se_vend_encore() {
        Long riz = articleSuivi(TypeDate.DLUO);
        entrerLot(riz, "5", "DLUO", LocalDate.now().minusDays(3));
        seVendExactement(riz, 5);
    }

    @Test
    void un_article_jamais_entre_est_absent_de_la_liste() {
        assertThat(disponible(article("Jamais entre", "100"))).isNull();
    }

    @Test
    void le_stock_d_un_autre_commerce_ne_se_lit_pas() {
        Long duPremier = idArticle;
        unMagasin();
        assertThat(disponible(duPremier)).isNull();
        assertThat(disponible(idArticle)).isEqualByComparingTo("10");
    }
}
