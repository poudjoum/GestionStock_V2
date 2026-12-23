package com.jumpy.tech.gestionstock.gestiondestock.fiscal;

import com.jumpy.tech.gestionstock.gestiondestock.AbstractIntegrationTest;
import com.jumpy.tech.gestionstock.gestiondestock.config.security.service.UserDetailsImpl;
import com.jumpy.tech.gestionstock.gestiondestock.dto.ArticleDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.CategoryDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.EntrepriseDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.LigneVenteDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.MvtStkDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.VenteDto;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ERole;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement;
import com.jumpy.tech.gestionstock.gestiondestock.exception.AccesRefuseException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.EntityNotFoundException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.BilanDto;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.DeclarationDto;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.DepenseDto;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.FaiteDto;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.PeriodeBilan;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.ReglagesFiscauxDto;
import com.jumpy.tech.gestionstock.gestiondestock.promotion.Calendrier;
import com.jumpy.tech.gestionstock.gestiondestock.service.ArticleService;
import com.jumpy.tech.gestionstock.gestiondestock.service.CategoryService;
import com.jumpy.tech.gestionstock.gestiondestock.service.EntrepriseService;
import com.jumpy.tech.gestionstock.gestiondestock.service.FactureService;
import com.jumpy.tech.gestionstock.gestiondestock.service.MvtStkService;
import com.jumpy.tech.gestionstock.gestiondestock.service.VenteService;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Les impots et le bilan de bout en bout : l'option, les droits, les montants et ce qui se fige. */
@AutoConfigureMockMvc
class ImpotsEtBilansTest extends AbstractIntegrationTest {

    private static final String API = "/gestiondestock/v1";

    @Autowired
    private MockMvc mockMvc;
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
    private Fiscalite fiscalite;
    @Autowired
    private Depenses depenses;
    @Autowired
    private Declarations declarations;
    @Autowired
    private Bilans bilans;
    @Autowired
    private Calendrier calendrier;
    @Autowired
    private JdbcTemplate jdbc;

    private LocalDate aujourdhui;
    /** Le mois dernier, et celui d'avant : finis quel que soit le jour du test. */
    private LocalDate dernier;
    private LocalDate avantDernier;
    private Long commerce;
    private Long article;

    @BeforeEach
    void unCommerceAuReel() {
        aujourdhui = calendrier.aujourdhui();
        dernier = aujourdhui.withDayOfMonth(1).minusMonths(1);
        avantDernier = dernier.minusMonths(1);
        commerce = nouveauCommerce();
    }

    @AfterEach
    void oublier() {
        SecurityContextHolder.clearContext();
    }

    // --- L'option et les droits ---------------------------------------------------------------

    @Test
    void sans_l_option_rien_ne_s_ouvre() {
        jdbc.update("update entreprise set fiscalite_active = false where id = ?", commerce);
        assertThatThrownBy(() -> declarations.echeancier()).isInstanceOf(AccesRefuseException.class);
        assertThatThrownBy(() -> bilans.dresser(PeriodeBilan.MOIS, dernier)).isInstanceOf(AccesRefuseException.class);
        assertThatThrownBy(() -> depenses.lister(dernier, aujourdhui)).isInstanceOf(AccesRefuseException.class);
        assertThatThrownBy(() -> fiscalite.lire()).isInstanceOf(AccesRefuseException.class);
    }

    @Test
    void l_administrateur_et_le_comptable_seuls_lisent_les_impots() throws Exception {
        for (ERole r : List.of(ERole.ROLE_ADMIN, ERole.ROLE_COMPTABLE)) {
            mockMvc.perform(get(API + "/fiscal/declarations").with(role(r))).andExpect(status().isOk());
        }
        for (ERole r : List.of(ERole.ROLE_MANAGER, ERole.ROLE_CAISSIER, ERole.ROLE_MAGASINIER)) {
            mockMvc.perform(get(API + "/fiscal/etat").with(role(r))).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(true));
            for (String chemin : List.of("/fiscal/declarations", "/fiscal/reglages", "/fiscal/bilan?periode=MOIS&jour=" + dernier,
                    "/fiscal/bilan.xlsx?periode=MOIS&jour=" + dernier, "/fiscal/depenses?debut=" + dernier + "&fin=" + aujourdhui)) {
                mockMvc.perform(get(API + chemin).with(role(r))).andExpect(status().isForbidden());
            }
        }
        // Revenir sur une declaration : l'administrateur seul.
        mockMvc.perform(delete(API + "/fiscal/declarations/1").with(role(ERole.ROLE_COMPTABLE))).andExpect(status().isForbidden());
    }

    @Test
    void seul_l_editeur_ouvre_l_option() throws Exception {
        String chemin = API + "/plateforme/commerces/" + commerce + "/fiscalite?active=false";
        mockMvc.perform(post(chemin).with(role(ERole.ROLE_ADMIN))).andExpect(status().isForbidden());
        mockMvc.perform(post(chemin).with(role(ERole.ROLE_SUPER_ADMIN))).andExpect(status().isOk())
                .andExpect(jsonPath("$.fiscaliteActive").value(false)).andExpect(jsonPath("$.rhPaieActive").value(false));
    }

    @Test
    void un_commerce_ne_voit_ni_ne_touche_ce_qui_est_a_un_autre() {
        regler(RegimeFiscal.REEL, dernier, "0", "0");
        Long depense = depenses.enregistrer(null, depense(dernier, CategorieDepense.LOYER, "50000", "0", ModeReglement.VIREMENT)).id();
        declarations.noterFaite(new FaiteDto(TypeDeclaration.TVA, dernier, aujourdhui, null));
        Long faite = trouver(TypeDeclaration.TVA, dernier).id();

        nouveauCommerce();
        assertThat(declarations.echeancier().configure()).isFalse();
        assertThat(depenses.lister(dernier, aujourdhui)).isEmpty();
        assertThatThrownBy(() -> depenses.supprimer(depense)).isInstanceOf(EntityNotFoundException.class);
        assertThatThrownBy(() -> declarations.retirer(faite)).isInstanceOf(EntityNotFoundException.class);
    }

    // --- Le reel ------------------------------------------------------------------------------

    @Test
    void la_tva_et_l_acompte_du_mois() {
        vendre("100", avantDernier.plusDays(3), true);
        regler(RegimeFiscal.REEL, avantDernier, "5000", "0");
        // 11 925 de TVA recuperable ; 8 050 payee en especes sur une facture trop grosse, donc perdue.
        depenses.enregistrer(null, depense(avantDernier.plusDays(5), CategorieDepense.LOYER, "73875", "11925", ModeReglement.VIREMENT));
        DepenseDto especes = depenses.enregistrer(null, depense(avantDernier.plusDays(5), CategorieDepense.ENTRETIEN, "100000", "8050", ModeReglement.ESPECES));
        assertThat(especes.tvaDeductible()).isEqualByComparingTo("0");
        assertThat(especes.tvaRefusee()).contains("espèces");

        // 100 000 F de ventes : 19 250 de TVA, moins 11 925, moins les 5 000 de credit.
        DeclarationDto tva = trouver(TypeDeclaration.TVA, avantDernier);
        assertThat(tva.montant()).isEqualByComparingTo("2325");
        assertThat(tva.echeance()).isEqualTo(dernier.withDayOfMonth(15));
        assertThat(tva.etat()).isEqualTo(dernier.withDayOfMonth(15).isBefore(aujourdhui) ? EtatDeclaration.EN_RETARD : EtatDeclaration.A_FAIRE);
        assertThat(trouver(TypeDeclaration.ACOMPTE, avantDernier).montant()).isEqualByComparingTo("2200");
        assertThat(trouver(TypeDeclaration.TVA, aujourdhui.withDayOfMonth(1)).etat()).isEqualTo(EtatDeclaration.EN_COURS);
    }

    @Test
    void le_credit_de_tva_passe_au_mois_suivant() {
        vendre("100", dernier.plusDays(2), true);
        regler(RegimeFiscal.REEL, avantDernier, "0", "0");
        depenses.enregistrer(null, depense(avantDernier, CategorieDepense.MARCHANDISES, "59625", "9625", ModeReglement.VIREMENT));
        DeclarationDto premier = trouver(TypeDeclaration.TVA, avantDernier);
        assertThat(premier.montant()).isEqualByComparingTo("0");
        assertThat(premier.creditReporte()).isEqualByComparingTo("9625");
        assertThat(trouver(TypeDeclaration.TVA, dernier).montant()).isEqualByComparingTo("9625");
    }

    @Test
    void une_declaration_notee_faite_ne_bouge_plus() {
        Long vente = vendre("100", avantDernier.plusDays(3), true);
        regler(RegimeFiscal.REEL, avantDernier, "0", "0");
        assertThatThrownBy(() -> declarations.noterFaite(new FaiteDto(TypeDeclaration.TVA, dernier, aujourdhui, null)))
                .isInstanceOf(InvalidEntityException.class).hasMessageContaining("Notez d'abord");
        assertThatThrownBy(() -> declarations.noterFaite(new FaiteDto(TypeDeclaration.TVA, aujourdhui.withDayOfMonth(1), aujourdhui, null)))
                .isInstanceOf(InvalidEntityException.class).hasMessageContaining("pas finie");
        declarations.noterFaite(new FaiteDto(TypeDeclaration.TVA, avantDernier, aujourdhui, " Q-2026-77 "));
        assertThatThrownBy(() -> declarations.noterFaite(new FaiteDto(TypeDeclaration.TVA, avantDernier, aujourdhui, null)))
                .isInstanceOf(InvalidEntityException.class).hasMessageContaining("déjà");

        jdbc.update("update facture set annulee = true where id_vente = ?", vente);
        DeclarationDto faite = trouver(TypeDeclaration.TVA, avantDernier);
        assertThat(faite.etat()).isEqualTo(EtatDeclaration.FAITE);
        assertThat(faite.reference()).isEqualTo("Q-2026-77");
        assertThat(faite.montant()).isEqualByComparingTo("19250");
        assertThat(faite.lignes()).hasSize(3);
        assertThat(faite.montantActuel()).isEqualByComparingTo("0");

        // Une facture retrouvee apres coup se deduit au premier mois encore ouvert.
        DepenseDto tardive = depenses.enregistrer(null, depense(avantDernier, CategorieDepense.LOYER, "59625", "9625", ModeReglement.VIREMENT));
        assertThat(tardive.moisTva()).isEqualTo(dernier);
        declarations.noterFaite(new FaiteDto(TypeDeclaration.TVA, dernier, aujourdhui, null));
        assertThatThrownBy(() -> depenses.supprimer(tardive.id())).isInstanceOf(InvalidEntityException.class).hasMessageContaining("déjà déclarée");
        assertThatThrownBy(() -> declarations.retirer(faite.id())).isInstanceOf(InvalidEntityException.class).hasMessageContaining("mois suivants");
        assertThatThrownBy(() -> regler(RegimeFiscal.REEL, avantDernier, "700", "0")).isInstanceOf(InvalidEntityException.class);
        declarations.retirer(trouver(TypeDeclaration.TVA, dernier).id());
        depenses.supprimer(tardive.id());
        declarations.retirer(faite.id());
        assertThat(trouver(TypeDeclaration.TVA, avantDernier).etat()).isNotEqualTo(EtatDeclaration.FAITE);
    }

    @Test
    void les_ventes_sans_facture_sont_signalees() {
        vendre("10", dernier.plusDays(1), false);
        regler(RegimeFiscal.REEL, dernier, "0", "0");
        assertThat(trouver(TypeDeclaration.ACOMPTE, dernier).montant()).isEqualByComparingTo("220");
        assertThat(trouver(TypeDeclaration.TVA, dernier).montant()).isEqualByComparingTo("0");
        assertThat(declarations.echeancier().alertes()).anyMatch(a -> a.startsWith("1 vente(s) récente(s) sans facture, pour 10 000 F"));
    }

    @Test
    void les_salaires_valides_donnent_la_cnps_et_les_impots() {
        paie(dernier, "VALIDEE");
        regler(RegimeFiscal.REEL, dernier, "0", "0");
        assertThat(trouver(TypeDeclaration.CNPS, dernier).montant()).isEqualByComparingTo("16800");
        assertThat(trouver(TypeDeclaration.SALAIRES, dernier).montant()).isEqualByComparingTo("5500");
        jdbc.update("update periode_paie set statut = 'BROUILLON' where id_entreprise = ?", commerce);
        assertThat(trouver(TypeDeclaration.CNPS, dernier).montant()).isNull();
        assertThatThrownBy(() -> declarations.noterFaite(new FaiteDto(TypeDeclaration.CNPS, dernier, aujourdhui, null)))
                .isInstanceOf(InvalidEntityException.class).hasMessageContaining("paie");
    }

    // --- L'impot unique -----------------------------------------------------------------------

    @Test
    void a_l_impot_unique_ni_tva_ni_acompte() {
        jdbc.update("update entreprise set assujettie_tva = false where id = ?", commerce);
        LocalDate janvier = aujourdhui.withDayOfYear(1);
        vendre("3000", aujourdhui, true);
        regler(RegimeFiscal.IGS, janvier, "9999", "0");
        assertThat(declarations.echeancier().declarations()).extracting(DeclarationDto::type)
                .doesNotContain(TypeDeclaration.TVA, TypeDeclaration.ACOMPTE);
        DeclarationDto igs = trouver(TypeDeclaration.IGS, janvier);
        assertThat(igs.montant()).isEqualByComparingTo(janvier.getYear() >= 2027 ? "100000" : "150000");
        assertThat(igs.echeance()).isEqualTo(LocalDate.of(aujourdhui.getYear() + 1, 4, 15));
        assertThat(igs.etat()).isEqualTo(EtatDeclaration.EN_COURS);
        // Sous 10 millions, pas de declaration annuelle detaillee ; l'annee d'avant, inconnue, reste a dire.
        assertThat(declarations.echeancier().declarations()).noneMatch(d -> d.type() == TypeDeclaration.ANNUELLE && d.debut().equals(janvier));
        assertThat(trouver(TypeDeclaration.IGS, janvier.minusYears(1)).note()).contains("réglages");
    }

    @Test
    void les_trimestres_font_ensemble_le_tarif_de_l_annee() {
        LocalDate janvier = aujourdhui.withDayOfYear(1).minusYears(1);
        // 1 million au premier trimestre, 5 au dernier : le rythme trompe, le quatrieme trimestre solde.
        vendre("1000", janvier.plusDays(10), true);
        vendre("5000", janvier.plusMonths(10), true);
        fiscalite.regler(new ReglagesFiscauxDto(false, RegimeFiscal.IGS, ActiviteFiscale.COMMERCE, CentreImpots.LOCAL, false, false,
                true, false, janvier, null, null, null));
        List<DeclarationDto> quatre = declarations.echeancier().declarations().stream()
                .filter(d -> d.type() == TypeDeclaration.IGS && d.debut().getYear() == janvier.getYear()).toList();
        assertThat(quatre).hasSize(4);
        boolean loi2027 = janvier.getYear() >= 2027;
        assertThat(quatre.get(0).montant()).isEqualByComparingTo(loi2027 ? "25000" : "37500");
        assertThat(quatre.get(0).echeance()).isEqualTo(janvier.withMonth(4).withDayOfMonth(15));
        assertThat(quatre.stream().map(DeclarationDto::montant).reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo(loi2027 ? "240000" : "300000");
    }

    @Test
    void approcher_puis_passer_les_50_millions_previent() {
        jdbc.update("update entreprise set assujettie_tva = false where id = ?", commerce);
        LocalDate janvier = aujourdhui.withDayOfYear(1);
        vendre("40000", aujourdhui, true);
        regler(RegimeFiscal.IGS, janvier, "0", "0");
        assertThat(declarations.echeancier().alertes()).singleElement().asString().contains("40 000 000 F").contains("vous passerez");
        vendre("10000", aujourdhui, true);
        assertThat(declarations.echeancier().alertes()).singleElement().asString().contains("ne s'applique plus");
    }

    // --- Le bilan -----------------------------------------------------------------------------

    @Test
    void le_bilan_du_mois_retire_tout_ce_que_le_commerce_a_paye() throws Exception {
        Long vente = vendre("100", dernier.plusDays(3), true);
        jdbc.update("update ligne_vente set cout_unitaire = 600 where id_vente = ?", vente);
        vendre("20", avantDernier.plusDays(3), true);
        paie(dernier, "VALIDEE");
        regler(RegimeFiscal.REEL, avantDernier, "0", "0");
        depenses.enregistrer(null, depense(dernier.plusDays(1), CategorieDepense.LOYER, "11925", "1925", ModeReglement.VIREMENT));
        depenses.enregistrer(null, depense(dernier.plusDays(1), CategorieDepense.MARCHANDISES, "30000", "0", ModeReglement.VIREMENT));

        BilanDto b = bilans.dresser(PeriodeBilan.MOIS, dernier.plusDays(9));
        assertThat(montant(b, "VENTES")).isEqualByComparingTo("100000");
        assertThat(montant(b, "MARGE")).isEqualByComparingTo("40000");
        // La TVA recuperee n'est pas une depense.
        assertThat(montant(b, "DEPENSE_LOYER")).isEqualByComparingTo("10000");
        assertThat(montant(b, "SALAIRES")).isEqualByComparingTo("100000");
        assertThat(montant(b, "CHARGES_PATRONALES")).isEqualByComparingTo("12600");
        // 40 000 - 10 000 - 112 600 ; les marchandises attendent d'etre vendues.
        assertThat(montant(b, "RESULTAT")).isEqualByComparingTo("-82600");
        assertThat(montant(b, "NET")).isEqualByComparingTo("-84800");
        assertThat(b.horsResultat()).extracting(FiscalDtos.PosteDto::code).contains("MARCHANDISES");
        assertThat(b.postes().get(0).precedent()).isEqualByComparingTo("20000");
        assertThat(b.enCours()).isFalse();

        BilanDto trimestre = bilans.dresser(PeriodeBilan.TRIMESTRE, dernier);
        BilanDto annee = bilans.dresser(PeriodeBilan.ANNEE, dernier);
        assertThat(annee.mois()).hasSizeBetween(1, 12);
        for (BilanDto x : List.of(trimestre, annee)) {
            for (var p : x.postes()) {
                assertThat(p.parMois()).hasSize(x.mois().size());
                assertThat(p.parMois().stream().reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo(p.montant());
            }
        }
        assertThatThrownBy(() -> bilans.dresser(PeriodeBilan.MOIS, aujourdhui.plusMonths(2))).isInstanceOf(InvalidEntityException.class);

        byte[] xlsx = mockMvc.perform(get(API + "/fiscal/bilan.xlsx?periode=MOIS&jour=" + dernier).with(role(ERole.ROLE_COMPTABLE)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try (XSSFWorkbook lu = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            assertThat(lu.getNumberOfSheets()).isEqualTo(4);
            assertThat(lu.getSheetAt(0).getRow(3).getCell(1).getNumericCellValue()).isEqualTo(100000);
            assertThat(lu.getSheetAt(1).getPhysicalNumberOfRows()).isEqualTo(5);
        }
    }

    @Test
    void les_sorties_de_caisse_comptent_sauf_les_marchandises() {
        vendre("10", dernier.plusDays(3), true);
        assertThat(bilans.dresser(PeriodeBilan.MOIS, dernier).alertes()).anyMatch(x -> x.startsWith("Aucune dépense notée pour 1 mois"));
        sortieDeCaisse("Transport", "1500");
        sortieDeCaisse("Achat de marchandise", "4000");
        BilanDto b = bilans.dresser(PeriodeBilan.MOIS, dernier);
        assertThat(montant(b, "CAISSE_Transport")).isEqualByComparingTo("1500");
        assertThat(montant(b, "RESULTAT")).isEqualByComparingTo("8500");
        // Le cout des articles n'est pas connu, et le regime pas choisi : le bilan le dit.
        assertThat(b.alertes()).anyMatch(a -> a.contains("prix d'achat")).anyMatch(a -> a.contains("régime"))
                .noneMatch(a -> a.contains("Aucune dépense"));
        assertThat(b.postes()).extracting(FiscalDtos.PosteDto::code).doesNotContain("NET");
    }

    @Test
    void une_depense_se_verifie_avant_de_s_ecrire() {
        for (DepenseDto fausse : List.of(
                depense(aujourdhui.plusDays(1), CategorieDepense.LOYER, "1000", "0", ModeReglement.ESPECES),
                depense(dernier.minusYears(4), CategorieDepense.LOYER, "1000", "0", ModeReglement.ESPECES),
                depense(dernier, CategorieDepense.LOYER, "0", "0", ModeReglement.ESPECES),
                depense(dernier, CategorieDepense.LOYER, "119250", "30000", ModeReglement.VIREMENT),
                depense(dernier, CategorieDepense.LOYER, "1000", "0", ModeReglement.BON_ACHAT),
                depense(dernier, null, "1000", "0", ModeReglement.ESPECES))) {
            assertThatThrownBy(() -> depenses.enregistrer(null, fausse)).isInstanceOf(InvalidEntityException.class);
        }
        assertThat(depenses.enregistrer(null, depense(dernier, CategorieDepense.LOYER, "119250", "19250", ModeReglement.VIREMENT)).id()).isNotNull();
    }

    @Test
    void les_reglages_proposent_les_ventes_deja_connues() {
        LocalDate janvier = aujourdhui.withDayOfYear(1);
        vendre("7", janvier.minusMonths(3), true);
        ReglagesFiscauxDto proposes = fiscalite.lire();
        assertThat(proposes.enregistres()).isFalse();
        assertThat(proposes.regime()).isEqualTo(RegimeFiscal.REEL);
        assertThat(proposes.ventesAnneePrecedente()).isEqualByComparingTo("7000");
        assertThat(fiscalite.ventesConnues(janvier).avant()).isEqualByComparingTo("0");
        // Passer a l'IGS retire la TVA recuperee qui n'est pas encore declaree.
        regler(RegimeFiscal.REEL, dernier, "0", "0");
        depenses.enregistrer(null, depense(dernier, CategorieDepense.LOYER, "11925", "1925", ModeReglement.VIREMENT));
        regler(RegimeFiscal.IGS, dernier, "0", "0");
        assertThat(depenses.lister(dernier, dernier)).singleElement()
                .satisfies(d -> assertThat(d.tvaDeductible()).isEqualByComparingTo("0"));
    }

    // --- Les outils ---------------------------------------------------------------------------

    private DeclarationDto trouver(TypeDeclaration type, LocalDate debut) {
        return declarations.echeancier().declarations().stream().filter(d -> d.type() == type && d.debut().equals(debut)).findFirst().orElseThrow();
    }

    private static BigDecimal montant(BilanDto b, String code) {
        return b.postes().stream().filter(p -> p.code().equals(code)).findFirst().orElseThrow().montant();
    }

    private void regler(RegimeFiscal regime, LocalDate depuis, String credit, String avant) {
        fiscalite.regler(new ReglagesFiscauxDto(false, regime, ActiviteFiscale.COMMERCE, CentreImpots.LOCAL, true, false, false, false,
                depuis, new BigDecimal(credit), new BigDecimal(avant), null));
    }

    private static DepenseDto depense(LocalDate jour, CategorieDepense categorie, String ttc, String tva, ModeReglement moyen) {
        return new DepenseDto(null, jour, categorie, null, "Bailleur", "M012345678901A", new BigDecimal(ttc), new BigDecimal(tva), moyen,
                null, true, null, null, null, null, null);
    }

    /** Une vente a 1 000 F l'unite, replacee au jour voulu. */
    private Long vendre(String quantite, LocalDate jour, boolean facturee) {
        VenteDto v = ventes.save(VenteDto.builder().code("V-" + UUID.randomUUID())
                .ligneVente(List.of(LigneVenteDto.builder().article(ArticleDto.builder().Id(article).build())
                        .quantite(new BigDecimal(quantite)).build())).build());
        OffsetDateTime quand = jour.atTime(0, 30).atZone(calendrier.fuseau()).toOffsetDateTime();
        jdbc.update("update vente set date_vente = ? where id = ?", quand, v.getId());
        if (facturee) {
            factures.emettre(v.getId());
            jdbc.update("update facture set date_emission = ? where id_vente = ?", quand, v.getId());
        }
        return v.getId();
    }

    private void paie(LocalDate mois, String statut) {
        Long employe = jdbc.queryForObject("insert into employe (id_entreprise, matricule, nom, sexe, embauche, creation_date) "
                + "values (?, 'E1', 'Kamga', 'F', ?, now()) returning id", Long.class, commerce, mois.minusYears(1));
        Long periode = jdbc.queryForObject("insert into periode_paie (id_entreprise, mois, statut, creation_date) values (?, ?, ?, now()) returning id",
                Long.class, commerce, mois, statut);
        Long bulletin = jdbc.queryForObject("insert into bulletin_paie (id_periode, id_employe, matricule, nom, embauche, heures_hebdo, "
                + "jours_ouvrables, jours_payes, salaire_base, brut, brut_taxable, base_cnps, retenues, charges_patronales, avances, net_a_payer, creation_date) "
                + "values (?, ?, 'E1', 'Kamga', ?, 40, 26, 26, 100000, 100000, 100000, 100000, 9700, 12600, 0, 90300, now()) returning id",
                Long.class, periode, employe, mois.minusYears(1));
        jdbc.update("insert into bulletin_ligne (id_bulletin, ordre, code, libelle, retenue, charge_patronale) values "
                + "(?, 0, 'PENSION', 'Pension', 4200, 4200), (?, 1, 'FAMILLE', 'Famille', null, 7000), (?, 2, 'RISQUE', 'Risque', null, 1400), "
                + "(?, 3, 'IRPP', 'IRPP', 5500, null)", bulletin, bulletin, bulletin, bulletin);
    }

    private void sortieDeCaisse(String categorie, String montant) {
        OffsetDateTime quand = dernier.plusDays(4).atStartOfDay(calendrier.fuseau()).toOffsetDateTime();
        List<String> colonnes = jdbc.queryForList("select id::text from session_caisse where id_entreprise = ?", String.class, commerce);
        Long session = colonnes.isEmpty() ? jdbc.queryForObject("insert into session_caisse (id_entreprise, id_site, id_caissier, statut, "
                + "ouverte_le, fond_ouverture, creation_date) values (?, (select min(id) from site where id_entreprise = ?), 1, 'OUVERTE', ?, 0, now()) returning id", Long.class, commerce, commerce, quand)
                : Long.valueOf(colonnes.get(0));
        jdbc.update("insert into mouvement_caisse (id_session_caisse, id_entreprise, type, mode, montant, date_mouvement, motif, categorie, creation_date) "
                + "values (?, ?, 'SORTIE', 'ESPECES', ?, ?, 'essai', ?, now())", session, commerce, new BigDecimal(montant), quand, categorie);
    }

    private Long nouveauCommerce() {
        Long id = sansCaisseObligatoire(entreprises.save(EntrepriseDto.builder().nom("Impots " + UUID.randomUUID())
                .registreCommerce("RC-" + UUID.randomUUID()).email(UUID.randomUUID() + "@exemple.test").tel("690000000").build())).getId();
        jdbc.update("update entreprise set fiscalite_active = true, assujettie_tva = true, taux_tva = 19.25 where id = ?", id);
        commerce = id;
        UserDetailsImpl u = personne(ERole.ROLE_ADMIN);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(u, null, u.getAuthorities()));
        CategoryDto rayon = categories.save(CategoryDto.builder().codeCategorie("CAT-" + UUID.randomUUID()).designation("Outils").build());
        article = articles.save(ArticleDto.builder().codeArticle("ART-" + UUID.randomUUID()).designation("Marteau")
                .prixUnitaireHt(new BigDecimal("1000")).category(rayon).build()).getId();
        mouvements.entreeStock(MvtStkDto.builder().article(ArticleDto.builder().Id(article).build())
                .quantite(new BigDecimal("100000")).build());
        return id;
    }

    private UserDetailsImpl personne(ERole role) {
        UserDetailsImpl u = new UserDetailsImpl(1L, "testeur", "testeur@exemple.cm", "x", commerce, List.of(new SimpleGrantedAuthority(role.name())));
        u.setIdsSites(Set.of());
        return u;
    }

    private RequestPostProcessor role(ERole role) {
        return SecurityMockMvcRequestPostProcessors.user(personne(role));
    }
}
