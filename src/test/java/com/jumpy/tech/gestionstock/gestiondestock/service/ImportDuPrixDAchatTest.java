package com.jumpy.tech.gestionstock.gestiondestock.service;

import com.jumpy.tech.gestionstock.gestiondestock.AbstractIntegrationTest;
import com.jumpy.tech.gestionstock.gestiondestock.config.security.service.UserDetailsImpl;
import com.jumpy.tech.gestionstock.gestiondestock.dto.ArticleDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.EntrepriseDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.RapportImportDto;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ERole;
import com.jumpy.tech.gestionstock.gestiondestock.entities.MvtStk;
import com.jumpy.tech.gestionstock.gestiondestock.repository.MvtStkRepository;
import com.jumpy.tech.gestionstock.gestiondestock.stock.CoutsMoyens;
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
 * Le prix d'achat HT, porte par l'import du catalogue.
 *
 * Il fait le cout de l'article tant qu'aucune commande fournisseur ne l'a fait entrer : c'est lui
 * qui valorise le stock initial et donne une marge aux premieres ventes.
 */
class ImportDuPrixDAchatTest extends AbstractIntegrationTest {

    /** Les colonnes facultatives dans un ordre qui n'est pas celui du modele : seul le nom compte. */
    private static final List<String> ENTETE = List.of(
            "code", "designation", "prix_ht", "taux_tva", "seuil_alerte", "categorie",
            "stock_initial", "prix_achat_ht");

    @Autowired
    private ImportArticleService importArticleService;
    @Autowired
    private ArticleService articleService;
    @Autowired
    private MvtStkRepository mvtStkRepository;
    @Autowired
    private CoutsMoyens coutsMoyens;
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
    void le_prix_d_achat_fait_le_cout_de_l_article_et_de_son_stock_initial() {
        importArticleService.importer(classeur(
                ligne("CIM50", "Ciment 50 kg", 4650, null, null, null, 120, 3900)), false);

        ArticleDto ciment = articleService.findByCodeArticle("CIM50");
        assertThat(ciment.getPrixAchatHt()).isEqualByComparingTo("3900");
        assertThat(coutsMoyens.de(ciment.getId())).isEqualByComparingTo("3900");
        List<MvtStk> mouvements = mvtStkRepository.findAllByArticlesIdOrderByDateMvtDesc(ciment.getId());
        assertThat(mouvements).singleElement()
                .satisfies(m -> assertThat(m.getCoutUnitaire()).isEqualByComparingTo("3900"));
    }

    @Test
    void une_cellule_vide_ne_l_efface_pas() {
        importArticleService.importer(classeur(ligne("CIM50", "Ciment 50 kg", 4650, null, null, null, null, 3900)), false);
        importArticleService.importer(classeur(ligne("CIM50", "Ciment 50 kg", 4800, null, null, null, null, null)), false);

        ArticleDto ciment = articleService.findByCodeArticle("CIM50");
        assertThat(ciment.getPrixUnitaireHt()).isEqualByComparingTo("4800");
        assertThat(ciment.getPrixAchatHt()).isEqualByComparingTo("3900");
    }

    @Test
    void un_achat_au_dessus_de_la_vente_est_signale_sans_bloquer() {
        RapportImportDto rapport = importArticleService.importer(classeur(
                ligne("CIM50", "Ciment 50 kg", 4650, null, null, null, null, 39000)), true);

        assertThat(rapport.refusees()).isEmpty();
        assertThat(rapport.creees()).isEqualTo(1);
        assertThat(rapport.avertissements()).singleElement()
                .satisfies(a -> assertThat(a.raison()).contains("à perte"));
    }

    @Test
    void un_prix_d_achat_faux_refuse_la_ligne() {
        RapportImportDto rapport = importArticleService.importer(classeur(
                ligne("CIM50", "Ciment 50 kg", 4650, null, null, null, null, -1),
                ligne("FER", "Fer de 8", 3500, null, null, null, null, "cher")), true);

        assertThat(rapport.refusees()).extracting(RapportImportDto.LigneRefuseeDto::raison)
                .anySatisfy(r -> assertThat(r).contains("Prix d'achat HT négatif"))
                .anySatisfy(r -> assertThat(r).contains("Prix d'achat HT illisible"));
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
