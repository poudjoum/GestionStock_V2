package com.jumpy.tech.gestionstock.gestiondestock.controller;

import com.jumpy.tech.gestionstock.gestiondestock.abonnement.AbonnementDtos.AbonnementDto;
import com.jumpy.tech.gestionstock.gestiondestock.abonnement.AbonnementDtos.InscriptionFaiteDto;
import com.jumpy.tech.gestionstock.gestiondestock.abonnement.AbonnementDtos.InscriptionLibreDto;
import com.jumpy.tech.gestionstock.gestiondestock.abonnement.AbonnementDtos.NouveauPaiementDto;
import com.jumpy.tech.gestionstock.gestiondestock.abonnement.AbonnementDtos.PaiementDto;
import com.jumpy.tech.gestionstock.gestiondestock.abonnement.AbonnementDtos.ReglagesDto;
import com.jumpy.tech.gestionstock.gestiondestock.abonnement.AbonnementDtos.TarifsDto;
import com.jumpy.tech.gestionstock.gestiondestock.abonnement.Abonnements;
import com.jumpy.tech.gestionstock.gestiondestock.abonnement.InscriptionLibre;
import com.jumpy.tech.gestionstock.gestiondestock.dto.CommerceDto;
import com.jumpy.tech.gestionstock.gestiondestock.service.PlateformeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static com.jumpy.tech.gestionstock.gestiondestock.utils.Constants.APP_ROOT;

/**
 * L'inscription libre et l'abonnement : la porte d'entree publique, ce que le commercant lit de
 * son abonnement, et ce que l'editeur en fait.
 */
@RestController
@Tag(name = "Abonnement", description = "Inscription libre des commerces, activation, paiements et tarifs")
public class AbonnementController {

    private final InscriptionLibre inscriptionLibre;
    private final Abonnements abonnements;
    private final PlateformeService plateformeService;

    public AbonnementController(InscriptionLibre inscriptionLibre, Abonnements abonnements,
                                PlateformeService plateformeService) {
        this.inscriptionLibre = inscriptionLibre;
        this.abonnements = abonnements;
        this.plateformeService = plateformeService;
    }

    @Operation(summary = "Inscrit un commerce et son gérant ; le commerce attend ensuite son activation")
    @PostMapping(value = APP_ROOT + "/inscription", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<InscriptionFaiteDto> inscrire(@RequestBody InscriptionLibreDto inscription,
                                                        HttpServletRequest requete) {
        return ResponseEntity.ok(inscriptionLibre.inscrire(inscription, adresse(requete)));
    }

    @Operation(summary = "L'année offerte et les tarifs, pour qui s'inscrit")
    @GetMapping(value = APP_ROOT + "/inscription/tarifs", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<TarifsDto> tarifs() {
        return ResponseEntity.ok(abonnements.tarifs());
    }

    @Operation(summary = "L'abonnement du commerce du compte connecté")
    @GetMapping(value = APP_ROOT + "/entreprises/mienne/abonnement", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<AbonnementDto> mien() {
        return ResponseEntity.ok(abonnements.mien());
    }

    @Operation(summary = "Ouvre à la vente un commerce inscrit par lui-même")
    @PostMapping(value = APP_ROOT + "/plateforme/commerces/{idCommerce}/activation",
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CommerceDto> activer(@PathVariable Long idCommerce) {
        abonnements.activer(idCommerce);
        return ResponseEntity.ok(plateformeService.fiche(idCommerce));
    }

    @Operation(summary = "Les paiements reçus d'un commerce, le plus récent d'abord")
    @GetMapping(value = APP_ROOT + "/plateforme/commerces/{idCommerce}/paiements",
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<PaiementDto>> paiements(@PathVariable Long idCommerce) {
        return ResponseEntity.ok(abonnements.paiements(idCommerce));
    }

    @Operation(summary = "Enregistre un paiement reçu et reporte l'échéance d'un mois ou d'un an")
    @PostMapping(value = APP_ROOT + "/plateforme/commerces/{idCommerce}/paiements",
            consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CommerceDto> enregistrerPaiement(@PathVariable Long idCommerce,
                                                           @RequestBody NouveauPaiementDto paiement) {
        abonnements.enregistrerPaiement(idCommerce, paiement);
        return ResponseEntity.ok(plateformeService.fiche(idCommerce));
    }

    @Operation(summary = "Les tarifs et les instructions de paiement")
    @GetMapping(value = APP_ROOT + "/plateforme/reglages", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ReglagesDto> reglages() {
        return ResponseEntity.ok(abonnements.reglages());
    }

    @Operation(summary = "Modifie les tarifs et les instructions de paiement")
    @PutMapping(value = APP_ROOT + "/plateforme/reglages", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ReglagesDto> modifierReglages(@RequestBody ReglagesDto reglages) {
        return ResponseEntity.ok(abonnements.modifierReglages(reglages));
    }

    /**
     * L'adresse de qui s'inscrit, pour limiter la cadence. Derriere le tunnel Cloudflare, la vraie
     * est dans CF-Connecting-IP ; l'adresse de la requete serait celle du tunnel, la meme pour tous.
     */
    private static String adresse(HttpServletRequest requete) {
        String cloudflare = requete.getHeader("CF-Connecting-IP");
        if (StringUtils.hasText(cloudflare)) {
            return cloudflare.trim();
        }
        String relais = requete.getHeader("X-Forwarded-For");
        if (StringUtils.hasText(relais)) {
            return relais.split(",")[0].trim();
        }
        return requete.getRemoteAddr();
    }
}
