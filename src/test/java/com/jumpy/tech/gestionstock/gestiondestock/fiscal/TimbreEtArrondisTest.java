package com.jumpy.tech.gestionstock.gestiondestock.fiscal;

import com.jumpy.tech.gestionstock.gestiondestock.AbstractIntegrationTest;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.LigneBilletageDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.OuvertureDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionsDeCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.config.security.service.UserDetailsImpl;
import com.jumpy.tech.gestionstock.gestiondestock.dto.ArticleDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.CategoryDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.EntrepriseDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.LigneVenteDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.MvtStkDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.ReglementDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.VenteDto;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ERole;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.StatutReglement;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.DeclarationDto;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.ReglagesFiscauxDto;
import com.jumpy.tech.gestionstock.gestiondestock.promotion.Calendrier;
import com.jumpy.tech.gestionstock.gestiondestock.rapport.RapportComptableService;
import com.jumpy.tech.gestionstock.gestiondestock.repository.ReglementRepository;
import com.jumpy.tech.gestionstock.gestiondestock.service.ArticleService;
import com.jumpy.tech.gestionstock.gestiondestock.service.CategoryService;
import com.jumpy.tech.gestionstock.gestiondestock.service.EntrepriseService;
import com.jumpy.tech.gestionstock.gestiondestock.service.FactureService;
import com.jumpy.tech.gestionstock.gestiondestock.service.MvtStkService;
import com.jumpy.tech.gestionstock.gestiondestock.service.VenteService;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.Comptes;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.CompteDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TypeCompte;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;

/** Loi 2026/006 : le timbre des especes (article 470 ter) et les arrondis (article L 7 quater), en 2027. */
class TimbreEtArrondisTest extends AbstractIntegrationTest {

    private static final LocalDate JANVIER = LocalDate.of(2027, 1, 1);

    @MockitoSpyBean
    private Calendrier calendrier;
    @Autowired
    private EntrepriseService entreprises;
    @Autowired
    private CategoryService categories;
    @Autowired
    private ArticleService articles;
    @Autowired
    private VenteService ventes;
    @Autowired
    private FactureService factures;
    @Autowired
    private MvtStkService mouvements;
    @Autowired
    private SessionsDeCaisse caisses;
    @Autowired
    private Fiscalite fiscalite;
    @Autowired
    private Declarations declarations;
    @Autowired
    private RapportComptableService rapports;
    @Autowired
    private ReglementRepository reglements;
    @Autowired
    private Comptes comptes;
    @Autowired
    private JdbcTemplate jdbc;

    private Long commerce;
    private Long article;

    @BeforeEach
    void unCommerceEnJanvier2027() {
        nousSommesLe(LocalDate.of(2027, 1, 20));
        commerce = sansCaisseObligatoire(entreprises.save(EntrepriseDto.builder().nom("Timbre " + UUID.randomUUID())
                .registreCommerce("RC-" + UUID.randomUUID()).email(UUID.randomUUID() + "@exemple.test").tel("690000000").build())).getId();
        jdbc.update("update entreprise set fiscalite_active = true, assujettie_tva = false where id = ?", commerce);
        UserDetailsImpl u = new UserDetailsImpl(ThreadLocalRandom.current().nextLong(1_000_000L, Long.MAX_VALUE / 2), "testeur",
                "testeur@exemple.cm", "x", commerce, List.of(new SimpleGrantedAuthority(ERole.ROLE_ADMIN.name())));
        u.setIdsSites(Set.of());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(u, null, u.getAuthorities()));
        CategoryDto rayon = categories.save(CategoryDto.builder().codeCategorie("CAT-" + UUID.randomUUID()).designation("Outils").build());
        article = articles.save(ArticleDto.builder().codeArticle("ART-" + UUID.randomUUID()).designation("Marteau")
                .prixUnitaireHt(BigDecimal.ONE).category(rayon).build()).getId();
        mouvements.entreeStock(MvtStkDto.builder().article(ArticleDto.builder().Id(article).build())
                .quantite(new BigDecimal("100000000")).build());
    }

    @AfterEach
    void oublier() {
        SecurityContextHolder.clearContext();
    }

    // --- Le timbre ----------------------------------------------------------------------------

    @Test
    void a_partir_de_100_000_F_en_especes_le_client_paie_1_pour_cent_en_plus() {
        Long f = facture("250400");
        ReglementDto r = payer(f, "250400", ModeReglement.ESPECES);
        assertThat(r.getMontant()).isEqualByComparingTo("250400");
        assertThat(r.getTimbre()).isEqualByComparingTo("2500");
        // Le timbre ne regle rien : la facture est payee par son montant, exactement.
        assertThat(factures.findById(f)).satisfies(x -> {
            assertThat(x.getMontantRegle()).isEqualByComparingTo("250400");
            assertThat(x.getStatutReglement()).isEqualTo(StatutReglement.REGLEE);
            assertThat(x.getTimbre()).isEqualByComparingTo("2500");
        });
    }

    @Test
    void rien_sous_100_000_F_ni_par_un_autre_moyen_ni_avant_2027() {
        assertThat(payer(facture("99999"), "99999", ModeReglement.ESPECES).getTimbre()).isZero();
        for (ModeReglement mode : List.of(ModeReglement.MOBILE_MONEY, ModeReglement.VIREMENT, ModeReglement.CHEQUE)) {
            assertThat(payer(facture("500000"), "500000", mode).getTimbre()).isZero();
        }
        // Moitie en especes, moitie par virement : les especes restent sous 100 000 F.
        Long f = facture("180000");
        payer(f, "90000", ModeReglement.VIREMENT);
        assertThat(payer(f, "90000", ModeReglement.ESPECES).getTimbre()).isZero();
        nousSommesLe(LocalDate.of(2026, 12, 31));
        assertThat(payer(facture("500000"), "500000", ModeReglement.ESPECES).getTimbre()).isZero();
    }

    @Test
    void les_versements_d_une_meme_facture_s_additionnent() {
        Long f = facture("200000");
        ReglementDto premier = payer(f, "60000", ModeReglement.ESPECES);
        assertThat(premier.getTimbre()).isZero();
        assertThat(payer(f, "60000", ModeReglement.ESPECES).getTimbre()).isEqualByComparingTo("1200");
        assertThat(payer(f, "80000", ModeReglement.ESPECES).getTimbre()).isEqualByComparingTo("800");
        // Un versement repris est rendu, avec son timbre ; sous 100 000 F, il n'en reste rien.
        factures.supprimerReglement(f, premier.getId());
        assertThat(factures.findById(f).getTimbre()).isEqualByComparingTo("1400");
        factures.supprimerReglement(f, factures.reglements(f).get(0).getId());
        assertThat(factures.findById(f).getTimbre()).isZero();
    }

    @Test
    void une_vente_hors_ligne_porte_aussi_son_timbre() {
        Long vente = vente("300000");
        // Le client a tendu 310 000 F : la facture en prend 300 000, le timbre 3 000, le reste est rendu.
        factures.encaisserVenteSynchronisee(vente, ReglementDto.builder().montant(new BigDecimal("310000"))
                .mode(ModeReglement.ESPECES).build(), Instant.parse("2027-01-05T10:00:00Z"));
        assertThat(factures.findByVente(vente)).satisfies(x -> {
            assertThat(x.getMontantRegle()).isEqualByComparingTo("300000");
            assertThat(x.getTimbre()).isEqualByComparingTo("3000");
        });
        // Minuit a Douala, une heure plus tot a Greenwich : c'est l'heure du magasin qui compte.
        for (String[] cas : new String[][]{{"2026-12-31T22:59:59Z", "0"}, {"2026-12-31T23:00:00Z", "3000"}}) {
            Long autre = vente("300000");
            factures.encaisserVenteSynchronisee(autre, ReglementDto.builder().montant(new BigDecimal("300000"))
                    .mode(ModeReglement.ESPECES).build(), Instant.parse(cas[0]));
            assertThat(factures.findByVente(autre).getTimbre()).isEqualByComparingTo(cas[1]);
        }
    }

    @Test
    void le_timbre_est_dans_le_tiroir_et_a_part_dans_la_comptabilite() {
        Long tiroir = caisses.ouvrir(OuvertureDto.builder().billetage(List.of(new LigneBilletageDto(new BigDecimal("10000"), 1))).build()).getId();
        payer(facture("250000"), "250000", ModeReglement.ESPECES);
        assertThat(caisses.mesEncaissements()).singleElement().satisfies(e -> {
            assertThat(e.getMontant()).isEqualByComparingTo("250000");
            assertThat(e.getTimbre()).isEqualByComparingTo("2500");
        });
        assertThat(reglements.totauxParModePourSession(tiroir)).singleElement()
                .satisfies(l -> assertThat((BigDecimal) l[1]).isEqualByComparingTo("252500"));
        assertThat(comptes.enregistrer(null, new CompteDto(null, "Caisse", TypeCompte.CAISSE, null, BigDecimal.ZERO, JANVIER, false,
                List.of(ModeReglement.ESPECES), null)).solde()).isEqualByComparingTo("252500");
        var rapport = rapports.comptabilite(JANVIER, LocalDate.of(2027, 1, 31), true);
        assertThat(rapport.getTotalEncaisse()).isEqualByComparingTo("250000");
        assertThat(rapport.getTotalTimbre()).isEqualByComparingTo("2500");
    }

    @Test
    void le_timbre_se_reverse_le_15_du_mois_suivant_a_tous_les_regimes() {
        payer(facture("250000"), "250000", ModeReglement.ESPECES);
        payer(facture("120000"), "120000", ModeReglement.ESPECES);
        for (RegimeFiscal regime : RegimeFiscal.values()) {
            regler(regime);
            assertThat(trouver(TypeDeclaration.TIMBRE)).satisfies(d -> {
                assertThat(d.montant()).isEqualByComparingTo("3700");
                assertThat(d.echeance()).isEqualTo(LocalDate.of(2027, 2, 15));
                assertThat(d.titre()).startsWith("Timbre");
            });
        }
        nousSommesLe(LocalDate.of(2027, 2, 3));
        declarations.noterFaite(new FiscalDtos.FaiteDto(TypeDeclaration.TIMBRE, JANVIER, LocalDate.of(2027, 2, 3), "Q-1"));
        assertThat(trouver(TypeDeclaration.TIMBRE)).satisfies(d -> {
            assertThat(d.etat()).isEqualTo(EtatDeclaration.FAITE);
            assertThat(d.montantActuel()).isNull();
        });
    }

    // --- Les arrondis -------------------------------------------------------------------------

    @Test
    void la_tva_et_l_acompte_portent_sur_le_millier_inferieur() {
        jdbc.update("update entreprise set assujettie_tva = true, taux_tva = 19.25 where id = ?", commerce);
        Long v = vente("123456");
        jdbc.update("update vente set date_vente = '2027-01-10T10:00:00Z' where id = ?", v);
        factures.emettre(v);
        jdbc.update("update facture set date_emission = '2027-01-10T10:00:00Z' where id_vente = ?", v);
        regler(RegimeFiscal.REEL);
        // 123 456 F de ventes : 23 765 F de TVA facturee, 23 677 F declares sur 123 000 F.
        assertThat(trouver(TypeDeclaration.TVA).montant()).isEqualByComparingTo("23677");
        assertThat(trouver(TypeDeclaration.TVA).lignes()).anySatisfy(l -> assertThat(l.getLibelle()).contains("millier"));
        assertThat(trouver(TypeDeclaration.ACOMPTE).montant()).isEqualByComparingTo("2706");
    }

    // --- Les outils ---------------------------------------------------------------------------

    private void nousSommesLe(LocalDate jour) {
        doReturn(jour).when(calendrier).aujourdhui();
        doReturn(jour.atTime(12, 0).atZone(calendrier.fuseau()).toInstant()).when(calendrier).maintenant();
    }

    private void regler(RegimeFiscal regime) {
        fiscalite.regler(new ReglagesFiscauxDto(false, regime, ActiviteFiscale.COMMERCE, CentreImpots.LOCAL, true, false, false, false,
                JANVIER, BigDecimal.ZERO, BigDecimal.ZERO, null));
    }

    private DeclarationDto trouver(TypeDeclaration type) {
        return declarations.echeancier().declarations().stream().filter(d -> d.type() == type && d.debut().equals(JANVIER)).findFirst().orElseThrow();
    }

    /** L'article vaut 1 F : la quantite est le total. */
    private Long vente(String total) {
        return ventes.save(VenteDto.builder().code("V-" + UUID.randomUUID()).ligneVente(List.of(LigneVenteDto.builder()
                .article(ArticleDto.builder().Id(article).build()).quantite(new BigDecimal(total)).build())).build()).getId();
    }

    private Long facture(String total) {
        return factures.emettre(vente(total)).getId();
    }

    private ReglementDto payer(Long facture, String montant, ModeReglement mode) {
        return factures.regler(facture, ReglementDto.builder().montant(new BigDecimal(montant)).mode(mode).build());
    }
}
