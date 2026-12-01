package com.jumpy.tech.gestionstock.gestiondestock.service;

import com.jumpy.tech.gestionstock.gestiondestock.AbstractIntegrationTest;
import com.jumpy.tech.gestionstock.gestiondestock.config.security.service.UserDetailsImpl;
import com.jumpy.tech.gestionstock.gestiondestock.dto.ArticleDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.EntrepriseDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.MvtStkDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.RapportImportDto;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ERole;
import com.jumpy.tech.gestionstock.gestiondestock.entities.MotifMvtStk;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Le stock de depart, pose par l'import du catalogue.
 *
 * Un magasin qui s'installe a deja de la marchandise en rayon : sans cette colonne, il importe six
 * cents articles a zero et doit ensuite saisir six cents entrees a la main.
 */
class ImportDuStockInitialTest extends AbstractIntegrationTest {

    private static final List<String> ENTETE = List.of(
            "code", "designation", "prix_ht", "taux_tva", "seuil_alerte", "categorie", "unite", "stock_initial");

    @Autowired
    private ImportArticleService importArticleService;
    @Autowired
    private ArticleService articleService;
    @Autowired
    private MvtStkService mvtStkService;
    @Autowired
    private EntrepriseService entrepriseService;

    @BeforeEach
    void uneEntreprise() {
        Long idEntreprise = entrepriseService.save(EntrepriseDto.builder()
                .nom("Quincaillerie " + UUID.randomUUID())
                .registreCommerce("RC-" + UUID.randomUUID())
                .email("contact" + UUID.randomUUID() + "@exemple.test")
                .tel("690000000")
                .build()).getId();
        UserDetailsImpl principal = new UserDetailsImpl(1L, "gerant", "gerant@exemple.test",
                "x", idEntreprise, List.of(new SimpleGrantedAuthority(ERole.ROLE_ADMIN.name())));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }

    @AfterEach
    void oublierLUtilisateur() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void le_stock_initial_entre_avec_l_article_sous_son_propre_motif() {
        RapportImportDto simulation = importArticleService.importer(classeur(
                ligne("CIM50", "Ciment 50 kg", 4650, null, null, null, "pièce", 120),
                ligne("RIZ", "Riz parfumé", 650, null, null, null, "kg", 12.5),
                ligne("CLOU", "Clous", 50, null, null, null, "pièce", null)), true);
        assertThat(simulation.stocksInitiaux()).isEqualTo(2);
        assertThat(simulation.refusees()).isEmpty();

        importArticleService.importer(classeur(
                ligne("CIM50", "Ciment 50 kg", 4650, null, null, null, "pièce", 120),
                ligne("RIZ", "Riz parfumé", 650, null, null, null, "kg", 12.5),
                ligne("CLOU", "Clous", 50, null, null, null, "pièce", null)), false);

        ArticleDto ciment = articleService.findByCodeArticle("CIM50");
        assertThat(mvtStkService.stockReelArticle(ciment.getId())).isEqualByComparingTo("120");
        assertThat(mvtStkService.mvtStkArticle(ciment.getId()))
                .extracting(MvtStkDto::getMotif).containsExactly(MotifMvtStk.STOCK_INITIAL);
        assertThat(mvtStkService.stockReelArticle(articleService.findByCodeArticle("RIZ").getId()))
                .isEqualByComparingTo("12.5");
        assertThat(mvtStkService.mvtStkArticle(articleService.findByCodeArticle("CLOU").getId())).isEmpty();
    }

    @Test
    void un_reimport_ne_remet_pas_le_stock_d_un_article_qui_a_deja_bouge() {
        importArticleService.importer(classeur(
                ligne("CIM50", "Ciment 50 kg", 4650, null, null, null, "pièce", 120)), false);

        RapportImportDto rapport = importArticleService.importer(classeur(
                ligne("CIM50", "Ciment 50 kg", 4800, null, null, null, "pièce", 80)), false);

        assertThat(rapport.modifiees()).isEqualTo(1);
        assertThat(rapport.stocksInitiaux()).isZero();
        assertThat(rapport.avertissements()).singleElement()
                .satisfies(a -> assertThat(a.raison()).contains("déjà des mouvements"));
        ArticleDto ciment = articleService.findByCodeArticle("CIM50");
        // Le prix, lui, est repris : seule la quantite est laissee de cote.
        assertThat(ciment.getPrixUnitaireHt()).isEqualByComparingTo("4800");
        assertThat(mvtStkService.stockReelArticle(ciment.getId())).isEqualByComparingTo("120");
    }

    @Test
    void un_stock_faux_refuse_la_ligne() {
        RapportImportDto rapport = importArticleService.importer(classeur(
                ligne("CIM50", "Ciment 50 kg", 4650, null, null, null, "pièce", 2.5),
                ligne("SABLE", "Sable", 9000, null, null, null, "m3", -1),
                ligne("FER", "Fer de 8", 3500, null, null, null, "pièce", "beaucoup")), true);

        assertThat(rapport.refusees()).extracting(RapportImportDto.LigneRefuseeDto::raison)
                .anySatisfy(r -> assertThat(r).contains("nombre entier"))
                .anySatisfy(r -> assertThat(r).contains("négatif"))
                .anySatisfy(r -> assertThat(r).contains("illisible"));
        assertThat(rapport.creees()).isZero();
    }

    private static List<Object> ligne(Object... valeurs) {
        return Arrays.asList(valeurs);
    }

    @SafeVarargs
    private static MultipartFile classeur(List<Object>... lignes) {
        try (Workbook classeur = new XSSFWorkbook(); ByteArrayOutputStream sortie = new ByteArrayOutputStream()) {
            Sheet feuille = classeur.createSheet("Articles");
            Row entete = feuille.createRow(0);
            for (int c = 0; c < ENTETE.size(); c++) {
                entete.createCell(c).setCellValue(ENTETE.get(c));
            }
            for (int i = 0; i < lignes.length; i++) {
                Row ligne = feuille.createRow(i + 1);
                for (int c = 0; c < lignes[i].size(); c++) {
                    Object v = lignes[i].get(c);
                    if (v instanceof Number n) {
                        ligne.createCell(c).setCellValue(n.doubleValue());
                    } else if (v != null) {
                        ligne.createCell(c).setCellValue(v.toString());
                    }
                }
            }
            classeur.write(sortie);
            return new MockMultipartFile("fichier", "catalogue.xlsx", null, sortie.toByteArray());
        } catch (Exception impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
