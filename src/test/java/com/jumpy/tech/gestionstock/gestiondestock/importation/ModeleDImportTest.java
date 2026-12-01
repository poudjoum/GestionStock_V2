package com.jumpy.tech.gestionstock.gestiondestock.importation;

import com.jumpy.tech.gestionstock.gestiondestock.config.security.Cloisonnement;
import com.jumpy.tech.gestionstock.gestiondestock.dto.RapportImportDto;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Category;
import com.jumpy.tech.gestionstock.gestiondestock.repository.ArticleRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.CategoryRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.ClientRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.CodeBarresRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.ConditionnementRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.FournisseurRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.MvtStkRepository;
import com.jumpy.tech.gestionstock.gestiondestock.service.MvtStkService;
import com.jumpy.tech.gestionstock.gestiondestock.service.ImportRepertoireService.Repertoire;
import com.jumpy.tech.gestionstock.gestiondestock.service.Impl.ImportArticleServiceImpl;
import com.jumpy.tech.gestionstock.gestiondestock.service.Impl.ImportRepertoireServiceImpl;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Les modeles, sans base : leur mise en forme ne doit pas les rendre illisibles pour le lecteur.
 * Les tests d'integration le verifient aussi, mais ceux-ci tournent sans Docker.
 *
 * Avec {@code -Dmodele.sortie=<dossier>}, les classeurs y sont ecrits pour etre ouverts a la main.
 */
class ModeleDImportTest {

    private final Cloisonnement cloisonnement = mock(Cloisonnement.class);

    @Test
    void le_modele_du_catalogue_se_relit_lui_meme() throws Exception {
        when(cloisonnement.entrepriseCourante()).thenReturn(1L);
        CategoryRepository categories = mock(CategoryRepository.class);
        Category ciment = new Category();
        ciment.setCodeCat("CIMENT");
        Category fer = new Category();
        fer.setCodeCat("FER");
        when(categories.findAllByIdEntreprise(any())).thenReturn(List.of(fer, ciment));

        ImportArticleServiceImpl service = new ImportArticleServiceImpl(mock(ArticleRepository.class), categories,
                cloisonnement, mock(ConditionnementRepository.class), mock(CodeBarresRepository.class),
                mock(MvtStkRepository.class), mock(MvtStkService.class));
        byte[] modele = service.modele();
        ecrire("modele-articles.xlsx", modele);

        try (Workbook classeur = WorkbookFactory.create(new ByteArrayInputStream(modele))) {
            assertThat(classeur.getSheetName(0)).isEqualTo("Articles");
            Sheet articles = classeur.getSheetAt(0);
            assertThat(articles.getRow(ModeleClasseur.LIGNE_ENTETE).getCell(0).getStringCellValue()).isEqualTo("Code *");
            assertThat(articles.getDataValidations()).isNotEmpty();
            assertThat(classeur.getSheet("Mode d'emploi")).isNotNull();
            assertThat(classeur.isSheetHidden(classeur.getSheetIndex("Listes"))).isTrue();
        }

        RapportImportDto rapport = service.importer(
                new MockMultipartFile("fichier", "modele-articles.xlsx", null, modele), true);
        assertThat(rapport.refusees()).isEmpty();
        assertThat(rapport.lues()).isEqualTo(1);
        assertThat(rapport.creees()).isEqualTo(1);
        assertThat(rapport.conditionnements()).isEqualTo(1);
        assertThat(rapport.stocksInitiaux()).isEqualTo(1);
    }

    @Test
    void les_modeles_du_repertoire_se_relisent_eux_memes() throws Exception {
        when(cloisonnement.entrepriseCourante()).thenReturn(1L);
        ImportRepertoireServiceImpl service = new ImportRepertoireServiceImpl(
                mock(ClientRepository.class), mock(FournisseurRepository.class), cloisonnement);

        for (Repertoire repertoire : Repertoire.values()) {
            byte[] modele = service.modele(repertoire);
            ecrire("modele-" + repertoire.pluriel + ".xlsx", modele);
            RapportImportDto rapport = service.importer(repertoire,
                    new MockMultipartFile("fichier", "modele.xlsx", null, modele), true);
            assertThat(rapport.refusees()).isEmpty();
            assertThat(rapport.creees()).isEqualTo(2);
        }
    }

    private static void ecrire(String nom, byte[] contenu) throws Exception {
        String dossier = System.getProperty("modele.sortie");
        if (dossier != null && !dossier.isBlank()) {
            Files.write(Path.of(dossier, nom), contenu);
        }
    }
}
