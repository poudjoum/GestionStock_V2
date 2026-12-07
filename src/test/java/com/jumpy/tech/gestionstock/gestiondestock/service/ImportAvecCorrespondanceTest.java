package com.jumpy.tech.gestionstock.gestiondestock.service;

import com.jumpy.tech.gestionstock.gestiondestock.AbstractIntegrationTest;
import com.jumpy.tech.gestionstock.gestiondestock.config.security.service.UserDetailsImpl;
import com.jumpy.tech.gestionstock.gestiondestock.dto.ApercuClasseurDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.ArticleDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.CorrespondanceImportDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.EntrepriseDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.RapportImportDto;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ERole;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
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
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Importer la fiche que le commercant tient deja, sans la recopier dans le modele.
 *
 * Le classeur de ces tests est fait comme celui d'une vraie epicerie : un bandeau de titre, une
 * ligne de consigne, des en-tetes a eux — et le prix de vente dans une colonne intitulee
 * « Fournisseur ». Pas de code article.
 */
class ImportAvecCorrespondanceTest extends AbstractIntegrationTest {

    // A Date | B Désignation | C Catégorie | D Stock initial | E Stock physique | F Prix d'achat | G Fournisseur
    private static final List<Object> ENTETE = List.of("Date de mise à jour", "Désignation de l'article",
            "Catégorie", "Stock initial", "Stock physique", "Prix d'achat unitaire (FCFA)", "Fournisseur");

    /** La correspondance qu'un commercant choisirait : le prix de vente est en G. */
    private static final Map<String, Integer> COLONNES = Map.of(
            "designation", 1, "categorie", 2, "stock_initial", 4, "prix_achat_ht", 5, "prix_ht", 6);

    @Autowired
    private ImportArticleService importArticleService;
    @Autowired
    private ArticleService articleService;
    @Autowired
    private EntrepriseService entrepriseService;

    @BeforeEach
    void uneEntreprise() {
        Long idEntreprise = entrepriseService.save(EntrepriseDto.builder()
                .nom("Epicerie " + UUID.randomUUID())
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
    void l_apercu_trouve_l_en_tete_sous_le_bandeau_et_devine_les_colonnes() {
        ApercuClasseurDto apercu = importArticleService.apercu(fiche(
                ligne(null, "BEIGNETS AU LAIT", "Autre", 29, 107, 80, 100),
                ligne(null, "3X ENERGY", "Boissons", 24, 72, 605, 750)), null, null);

        assertThat(apercu.conforme()).isFalse();
        assertThat(apercu.feuilles()).containsExactly("Stock alimentation", "Mode d'emploi");
        assertThat(apercu.ligneEntete()).isEqualTo(3);
        assertThat(apercu.lignes()).isEqualTo(2);
        assertThat(apercu.colonnes()).hasSize(7);
        assertThat(apercu.colonnes().get(1).exemples()).containsExactly("BEIGNETS AU LAIT", "3X ENERGY");
        // Le stock physique, pas le stock du debut de periode. Le prix de vente, intitule
        // « Fournisseur », ne se devine pas : c'est a l'ecran de le faire dire.
        assertThat(apercu.proposition()).containsEntry("designation", 1)
                .containsEntry("categorie", 2)
                .containsEntry("stock_initial", 4)
                .containsEntry("prix_achat_ht", 5)
                .doesNotContainKey("prix_ht")
                .doesNotContainKey("code");
    }

    @Test
    void sans_colonne_de_code_les_codes_sont_generes_et_la_simulation_dit_vrai() {
        MultipartFile fiche = fiche(
                ligne(null, "BEIGNETS AU LAIT", "Autre", 29, 107, 80, 100),
                ligne(null, "CAKES  GROS ", "Autre", 2, 6, 1500, 2000));
        CorrespondanceImportDto correspondance = new CorrespondanceImportDto(0, 3, COLONNES);

        RapportImportDto simulation = importArticleService.importer(fiche, true, correspondance);
        RapportImportDto ecriture = importArticleService.importer(fiche, false, correspondance);

        assertThat(simulation.refusees()).isEmpty();
        assertThat(simulation.creees()).isEqualTo(2);
        assertThat(ecriture.creees()).isEqualTo(2);
        assertThat(ecriture.stocksInitiaux()).isEqualTo(2);

        ArticleDto cakes = articleService.findByCodeArticle("ART-00002");
        assertThat(cakes.getDesignation()).isEqualTo("CAKES GROS");
        assertThat(cakes.getPrixUnitaireHt()).isEqualByComparingTo("2000");
        assertThat(cakes.getPrixAchatHt()).isEqualByComparingTo("1500");
    }

    @Test
    void la_meme_fiche_rejouee_met_a_jour_au_lieu_de_doubler() {
        CorrespondanceImportDto correspondance = new CorrespondanceImportDto(0, 3, COLONNES);
        importArticleService.importer(fiche(ligne(null, "Beignets au lait", "Autre", 29, 107, 80, 100)),
                false, correspondance);

        RapportImportDto rejouee = importArticleService.importer(fiche(
                ligne(null, "BEIGNETS AU LAIT", "Autre", 29, 107, 80, 125),
                ligne(null, "PAINS MIE", "Autre", 2, 4, 400, 500)), false, correspondance);

        assertThat(rejouee.modifiees()).isEqualTo(1);
        assertThat(rejouee.creees()).isEqualTo(1);
        assertThat(articleService.findByCodeArticle("ART-00001").getPrixUnitaireHt()).isEqualByComparingTo("125");
        assertThat(articleService.findByCodeArticle("ART-00002").getDesignation()).isEqualTo("PAINS MIE");
    }

    @Test
    void deux_lignes_du_meme_article_sont_signalees() {
        RapportImportDto rapport = importArticleService.importer(fiche(
                ligne(null, "Raisin sec", "Épicerie", 5, 14, 250, 300),
                ligne(null, "RAISIN SEC", "Épicerie", 5, 14, 250, 300)), true,
                new CorrespondanceImportDto(0, 3, COLONNES));

        assertThat(rapport.refusees()).singleElement()
                .satisfies(r -> assertThat(r.raison()).contains("déjà ligne 4"));
    }

    @Test
    void une_correspondance_sans_prix_ou_a_colonne_double_est_refusee_d_emblee() {
        MultipartFile fiche = fiche(ligne(null, "PAINS MIE", "Autre", 2, 4, 400, 500));

        assertThatThrownBy(() -> importArticleService.importer(fiche, true,
                new CorrespondanceImportDto(0, 3, Map.of("designation", 1))))
                .isInstanceOf(InvalidEntityException.class)
                .hasMessageContaining("prix de vente");
        assertThatThrownBy(() -> importArticleService.importer(fiche, true,
                new CorrespondanceImportDto(0, 3, Map.of("designation", 1, "prix_ht", 6, "prix_achat_ht", 6))))
                .isInstanceOf(InvalidEntityException.class)
                .hasMessageContaining("deux champs");
    }

    @Test
    void une_colonne_sans_titre_a_droite_des_en_tetes_reste_proposee() {
        // Le prix de vente en H, saisi sans titre, apres la derniere colonne titree.
        ApercuClasseurDto apercu = importArticleService.apercu(fiche(
                ligne(null, "PAINS MIE", "Autre", 2, 4, 400, null, 500)), null, null);

        assertThat(apercu.colonnes()).anySatisfy(c -> {
            assertThat(c.lettre()).isEqualTo("H");
            assertThat(c.libelle()).isEqualTo("Colonne H");
            assertThat(c.exemples()).containsExactly("500");
        });
    }

    @Test
    void l_en_tete_devine_n_est_pas_une_ligne_de_donnees_plus_remplie() {
        // L'en-tete n'a pas de titre en A (la date), les lignes de donnees si : elles ont plus de
        // cellules remplies, mais leurs prix et leurs stocks sont des nombres.
        MultipartFile fiche = classeur(List.of(
                List.of("FICHE DE SUIVI"),
                Arrays.asList(null, "Désignation", "Catégorie", "Stock physique", "Prix d'achat", "Prix de vente"),
                ligne(46336, "BEIGNETS AU LAIT", "Autre", 107, 80, 100),
                ligne(46337, "PAINS MIE", "Autre", 4, 400, 500)));

        ApercuClasseurDto apercu = importArticleService.apercu(fiche, null, null);

        assertThat(apercu.ligneEntete()).isEqualTo(2);
        assertThat(apercu.lignes()).isEqualTo(2);
    }

    @Test
    void un_modele_retouche_garde_ses_conditionnements() {
        // Le modele, un en-tete renomme : il passe par la correspondance, avec sa colonne de code.
        Workbook classeur = new XSSFWorkbook();
        Sheet articles = classeur.createSheet("Articles");
        ecrire(articles.createRow(0), List.of("code", "designation", "prix_vente_ht", "taux_tva", "seuil_alerte", "categorie"));
        ecrire(articles.createRow(1), ligne("CIM50", "Ciment 50 kg", 4650, null, null, null));
        Sheet cond = classeur.createSheet("Conditionnements");
        ecrire(cond.createRow(0), List.of("code_article", "libelle", "contenance", "prix_ht", "code_barres"));
        ecrire(cond.createRow(1), ligne("CIM50", "Palette de 40", 40, 180000, null));

        RapportImportDto rapport = importArticleService.importer(fichier(classeur), true,
                new CorrespondanceImportDto(0, 1, Map.of("code", 0, "designation", 1, "prix_ht", 2)));

        assertThat(rapport.refusees()).isEmpty();
        assertThat(rapport.conditionnements()).isEqualTo(1);
    }

    @Test
    void sans_code_la_feuille_conditionnements_est_signalee_et_non_ignoree_en_silence() {
        Workbook classeur = new XSSFWorkbook();
        Sheet articles = classeur.createSheet("Articles");
        ecrire(articles.createRow(0), List.of("Désignation", "Prix"));
        ecrire(articles.createRow(1), ligne("Ciment 50 kg", 4650));
        Sheet cond = classeur.createSheet("Conditionnements");
        ecrire(cond.createRow(0), List.of("code_article", "libelle", "contenance", "prix_ht", "code_barres"));
        ecrire(cond.createRow(1), ligne("CIM50", "Palette de 40", 40, 180000, null));

        RapportImportDto rapport = importArticleService.importer(fichier(classeur), true,
                new CorrespondanceImportDto(0, 1, Map.of("designation", 0, "prix_ht", 1)));

        assertThat(rapport.creees()).isEqualTo(1);
        assertThat(rapport.avertissements()).anySatisfy(a -> {
            assertThat(a.raison()).contains("Feuille Conditionnements ignorée");
            // Le message porte sur une feuille, pas sur la ligne 1 des articles.
            assertThat(a.ligne()).isZero();
        });
    }

    @Test
    void une_designation_portee_par_deux_articles_du_catalogue_est_refusee() {
        // Deux articles au catalogue sous le meme nom, a la casse pres.
        MultipartFile modele = classeur(List.of(
                List.of("code", "designation", "prix_ht", "taux_tva", "seuil_alerte", "categorie"),
                ligne("123", "Coca", 500, null, null, null),
                ligne("456", "COCA", 500, null, null, null)));
        importArticleService.importer(modele, false);

        RapportImportDto rapport = importArticleService.importer(fiche(
                ligne(null, "coca", "Boissons", 10, 10, 400, 550)), true,
                new CorrespondanceImportDto(0, 3, COLONNES));

        assertThat(rapport.refusees()).singleElement().satisfies(r -> {
            assertThat(r.raison()).contains("Plusieurs articles du catalogue");
            // Ni « 123 » ni « 456 » : montrer l'un dirait qu'il a ete choisi.
            assertThat(r.code()).isNull();
        });
    }

    @Test
    void une_ligne_refusee_ne_consomme_pas_de_code() {
        // La ligne 4 n'a pas de prix : refusee. La ligne 5 prend donc ART-00001, et la ligne 4,
        // corrigee, prendra le suivant — aucun code annonce n'est perdu ni renumerote.
        RapportImportDto rapport = importArticleService.importer(fiche(
                ligne(null, "PAINS MIE", "Autre", 2, 4, 400, null),
                ligne(null, "RAISIN SEC", "Épicerie", 5, 14, 250, 300)), false,
                new CorrespondanceImportDto(0, 3, COLONNES));

        assertThat(rapport.refusees()).singleElement().satisfies(r -> {
            assertThat(r.ligne()).isEqualTo(4);
            assertThat(r.code()).isNull();
        });
        assertThat(articleService.findByCodeArticle("ART-00001").getDesignation()).isEqualTo("RAISIN SEC");
    }

    @Test
    void une_feuille_conditionnements_hors_modele_n_empeche_pas_les_articles_d_entrer() {
        // Le classeur du commercant : une feuille Conditionnements a lui, avec d'autres colonnes.
        Workbook classeur = new XSSFWorkbook();
        Sheet articles = classeur.createSheet("Articles");
        ecrire(articles.createRow(0), List.of("Code", "Désignation", "Prix"));
        ecrire(articles.createRow(1), ligne("CIM50", "Ciment 50 kg", 4650));
        Sheet cond = classeur.createSheet("Conditionnements");
        ecrire(cond.createRow(0), List.of("code_article", "libelle", "quantite", "prix"));
        ecrire(cond.createRow(1), ligne("CIM50", "Palette de 40", 40, 180000));

        RapportImportDto rapport = importArticleService.importer(fichier(classeur), false,
                new CorrespondanceImportDto(0, 1, Map.of("code", 0, "designation", 1, "prix_ht", 2)));

        assertThat(rapport.creees()).isEqualTo(1);
        assertThat(rapport.conditionnements()).isZero();
        assertThat(rapport.avertissements()).singleElement().satisfies(a -> {
            assertThat(a.ligne()).isZero();
            assertThat(a.raison()).contains("Feuille Conditionnements ignorée", "colonnes ne sont pas celles du modèle");
        });
        assertThat(articleService.findByCodeArticle("CIM50").getDesignation()).isEqualTo("Ciment 50 kg");
    }

    @Test
    void une_feuille_conditionnements_a_l_en_tete_renomme_est_signalee_et_non_oubliee() {
        Workbook classeur = new XSSFWorkbook();
        Sheet articles = classeur.createSheet("Articles");
        ecrire(articles.createRow(0), List.of("Code", "Désignation", "Prix"));
        ecrire(articles.createRow(1), ligne("CIM50", "Ciment 50 kg", 4650));
        Sheet cond = classeur.createSheet("Conditionnements");
        ecrire(cond.createRow(0), List.of("Réf article", "libelle", "contenance", "prix_ht", "code_barres"));
        ecrire(cond.createRow(1), ligne("CIM50", "Palette de 40", 40, 180000, null));

        RapportImportDto rapport = importArticleService.importer(fichier(classeur), true,
                new CorrespondanceImportDto(0, 1, Map.of("code", 0, "designation", 1, "prix_ht", 2)));

        assertThat(rapport.avertissements()).singleElement()
                .satisfies(a -> assertThat(a.raison()).contains("Feuille Conditionnements ignorée"));
    }

    @Test
    void une_feuille_conditionnements_laissee_vide_ne_dit_rien() {
        Workbook classeur = new XSSFWorkbook();
        Sheet articles = classeur.createSheet("Articles");
        ecrire(articles.createRow(0), List.of("Désignation", "Prix"));
        ecrire(articles.createRow(1), ligne("Ciment 50 kg", 4650));
        ecrire(classeur.createSheet("Conditionnements").createRow(0),
                List.of("code_article", "libelle", "contenance", "prix_ht", "code_barres"));

        RapportImportDto rapport = importArticleService.importer(fichier(classeur), true,
                new CorrespondanceImportDto(0, 1, Map.of("designation", 0, "prix_ht", 1)));

        assertThat(rapport.avertissements()).isEmpty();
    }

    @Test
    void une_ligne_de_donnees_riche_en_texte_ne_passe_pas_pour_l_en_tete() {
        // L'en-tete n'a que trois titres ; chaque ligne de donnees a quatre textes (code,
        // designation, categorie, unite), mais aussi un prix et un stock en nombres.
        MultipartFile fiche = classeur(List.of(
                Arrays.asList(null, "Désignation", null, null, "Prix", "Stock"),
                ligne("CIM50", "Ciment", "BTP", "pièce", 4650, 120),
                ligne("FER8", "Fer de 8", "BTP", "pièce", 3500, 40)));

        ApercuClasseurDto apercu = importArticleService.apercu(fiche, null, null);

        assertThat(apercu.ligneEntete()).isEqualTo(1);
        assertThat(apercu.lignes()).isEqualTo(2);
    }

    @Test
    void des_nombres_saisis_en_texte_ne_font_pas_passer_une_ligne_de_donnees_pour_l_en_tete() {
        // Tout est du texte, y compris la date et le prix : un tableur l'a laisse ainsi.
        MultipartFile fiche = classeur(List.of(
                Arrays.asList(null, "Désignation", "Catégorie", "Prix"),
                List.of("10/11/2026", "PAINS MIE", "Autre", "1 500"),
                List.of("11/11/2026", "RAISIN SEC", "Épicerie", "300")));

        ApercuClasseurDto apercu = importArticleService.apercu(fiche, null, null);

        assertThat(apercu.ligneEntete()).isEqualTo(1);
        assertThat(apercu.lignes()).isEqualTo(2);
    }

    @Test
    void un_en_tete_aux_titres_chiffres_est_quand_meme_trouve() {
        // Les contenances en titres de colonnes : autant de nombres que de textes dans l'en-tete.
        MultipartFile fiche = classeur(List.of(
                List.of("Désignation", "Prix", 50, 100),
                ligne("Huile", 1200, 3, 4),
                ligne("Lait", 900, 5, 6)));

        ApercuClasseurDto apercu = importArticleService.apercu(fiche, null, null);

        assertThat(apercu.ligneEntete()).isEqualTo(1);
        assertThat(apercu.colonnes()).hasSize(4);
    }

    @Test
    void sans_aucune_ligne_reconnue_la_plus_remplie_est_proposee() {
        // Que des nombres : aucun en-tete a reconnaitre. L'apercu ne reste pas vide pour autant.
        MultipartFile fiche = classeur(List.of(
                ligne(1, 2),
                ligne(3, 4, 5)));

        ApercuClasseurDto apercu = importArticleService.apercu(fiche, null, null);

        assertThat(apercu.ligneEntete()).isEqualTo(2);
        assertThat(apercu.colonnes()).isNotEmpty();
    }

    @Test
    void des_lignes_vides_mises_en_forme_en_haut_ne_cachent_pas_l_en_tete() {
        // Douze lignes creees mais vides (une mise en forme, une bordure), l'en-tete en ligne 13.
        Workbook classeur = new XSSFWorkbook();
        Sheet feuille = classeur.createSheet("Stock");
        for (int i = 0; i < 12; i++) {
            feuille.createRow(i).createCell(0);
        }
        ecrire(feuille.createRow(12), List.of("Désignation", "Prix"));
        ecrire(feuille.createRow(13), ligne("Savon", 250));

        ApercuClasseurDto apercu = importArticleService.apercu(fichier(classeur), null, null);

        assertThat(apercu.ligneEntete()).isEqualTo(13);
        assertThat(apercu.derniereLigne()).isEqualTo(14);
        assertThat(apercu.proposition()).containsEntry("designation", 0).containsEntry("prix_ht", 1);
    }

    @Test
    void une_feuille_conditionnements_placee_avant_les_articles_est_signalee() {
        Workbook classeur = new XSSFWorkbook();
        Sheet cond = classeur.createSheet("Conditionnements");
        ecrire(cond.createRow(0), List.of("code_article", "libelle", "contenance", "prix_ht", "code_barres"));
        ecrire(cond.createRow(1), ligne("CIM50", "Palette de 40", 40, 180000, null));
        Sheet articles = classeur.createSheet("Articles");
        ecrire(articles.createRow(0), List.of("Désignation", "Prix"));
        ecrire(articles.createRow(1), ligne("Ciment 50 kg", 4650));

        RapportImportDto rapport = importArticleService.importer(fichier(classeur), true,
                new CorrespondanceImportDto(1, 1, Map.of("designation", 0, "prix_ht", 1)));

        assertThat(rapport.creees()).isEqualTo(1);
        assertThat(rapport.avertissements()).singleElement()
                .satisfies(a -> assertThat(a.raison()).contains("Feuille Conditionnements ignorée"));
    }

    private static MultipartFile classeur(List<List<Object>> lignes) {
        Workbook classeur = new XSSFWorkbook();
        Sheet feuille = classeur.createSheet("Feuille");
        for (int i = 0; i < lignes.size(); i++) {
            ecrire(feuille.createRow(i), lignes.get(i));
        }
        return fichier(classeur);
    }

    private static MultipartFile fichier(Workbook classeur) {
        try (classeur; ByteArrayOutputStream sortie = new ByteArrayOutputStream()) {
            classeur.write(sortie);
            return new MockMultipartFile("fichier", "fiche.xlsx", null, sortie.toByteArray());
        } catch (Exception impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static List<Object> ligne(Object... valeurs) {
        return Arrays.asList(valeurs);
    }

    @SafeVarargs
    private static MultipartFile fiche(List<Object>... lignes) {
        try (Workbook classeur = new XSSFWorkbook(); ByteArrayOutputStream sortie = new ByteArrayOutputStream()) {
            Sheet feuille = classeur.createSheet("Stock alimentation");
            feuille.createRow(0).createCell(0).setCellValue("FICHE DE SUIVI DE STOCK");
            feuille.createRow(1).createCell(0).setCellValue("Renseigner les mouvements et compter régulièrement.");
            ecrire(feuille.createRow(2), ENTETE);
            for (int i = 0; i < lignes.length; i++) {
                ecrire(feuille.createRow(i + 3), lignes[i]);
            }
            classeur.createSheet("Mode d'emploi").createRow(0).createCell(0).setCellValue("1. Remplir chaque jour.");
            classeur.write(sortie);
            return new MockMultipartFile("fichier", "fiche.xlsx", null, sortie.toByteArray());
        } catch (Exception impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static void ecrire(Row ligne, List<Object> valeurs) {
        for (int c = 0; c < valeurs.size(); c++) {
            Object v = valeurs.get(c);
            if (v instanceof Number n) {
                ligne.createCell(c).setCellValue(n.doubleValue());
            } else if (v != null) {
                ligne.createCell(c).setCellValue(v.toString());
            }
        }
    }
}
