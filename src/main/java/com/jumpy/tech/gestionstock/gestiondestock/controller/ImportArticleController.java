package com.jumpy.tech.gestionstock.gestiondestock.controller;

import com.jumpy.tech.gestionstock.gestiondestock.controller.api.ImportArticleControllerApi;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jumpy.tech.gestionstock.gestiondestock.dto.ApercuClasseurDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.CorrespondanceImportDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.RapportImportDto;
import com.jumpy.tech.gestionstock.gestiondestock.exception.ErrorCodes;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import com.jumpy.tech.gestionstock.gestiondestock.service.ImportArticleService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Voir {@link ImportArticleControllerApi}. */
@RestController
public class ImportArticleController implements ImportArticleControllerApi {

    /** Le type d'un classeur .xlsx, tel que l'attend un navigateur pour l'ouvrir dans un tableur. */
    private static final MediaType CLASSEUR = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final ImportArticleService importArticleService;
    private final ObjectMapper json;

    public ImportArticleController(ImportArticleService importArticleService, ObjectMapper json) {
        this.importArticleService = importArticleService;
        this.json = json;
    }

    @Override
    public ResponseEntity<RapportImportDto> importer(MultipartFile fichier, boolean simulation, String correspondance) {
        return ResponseEntity.ok(importArticleService.importer(fichier, simulation, lire(correspondance)));
    }

    @Override
    public ResponseEntity<ApercuClasseurDto> apercu(MultipartFile fichier, Integer feuille, Integer ligneEntete) {
        return ResponseEntity.ok(importArticleService.apercu(fichier, feuille, ligneEntete));
    }

    /**
     * La correspondance voyage en texte JSON a cote du fichier : une requete multipart ne porte
     * pas d'objet, et une partie JSON typee obligerait chaque client a poser son en-tete.
     */
    private CorrespondanceImportDto lire(String correspondance) {
        if (correspondance == null || correspondance.isBlank()) {
            return null;
        }
        try {
            return json.readValue(correspondance, CorrespondanceImportDto.class);
        } catch (JsonProcessingException illisible) {
            throw new InvalidEntityException("Correspondance des colonnes illisible", ErrorCodes.IMPORT_NOT_VALID);
        }
    }

    @Override
    public ResponseEntity<byte[]> modele() {
        byte[] classeur = importArticleService.modele();
        return ResponseEntity.ok()
                .contentType(CLASSEUR)
                // `attachment` et non `inline` : ce fichier est fait pour etre enregistre et
                // rempli, pas regarde dans un onglet.
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("modele-articles.xlsx").build().toString())
                .body(classeur);
    }
}
