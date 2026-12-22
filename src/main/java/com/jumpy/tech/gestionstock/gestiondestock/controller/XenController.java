package com.jumpy.tech.gestionstock.gestiondestock.controller;

import com.jumpy.tech.gestionstock.gestiondestock.xen.ComptesXen;
import com.jumpy.tech.gestionstock.gestiondestock.xen.PaiementsXen;
import com.jumpy.tech.gestionstock.gestiondestock.xen.XenDtos.AbonnementXenDto;
import com.jumpy.tech.gestionstock.gestiondestock.xen.XenDtos.CompteXenDto;
import com.jumpy.tech.gestionstock.gestiondestock.xen.XenDtos.EtatXenDto;
import com.jumpy.tech.gestionstock.gestiondestock.xen.XenDtos.NumeroXenDto;
import com.jumpy.tech.gestionstock.gestiondestock.xen.XenDtos.PaiementXenDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

import static com.jumpy.tech.gestionstock.gestiondestock.utils.Constants.APP_ROOT;

/** Payer et encaisser avec Xen, le portefeuille commun des applications. */
@RestController
@Tag(name = "Xen", description = "Paiement par QR au comptoir, compte Xen du commerce, abonnement")
public class XenController {

    private final PaiementsXen paiements;
    private final ComptesXen comptes;

    public XenController(PaiementsXen paiements, ComptesXen comptes) {
        this.paiements = paiements;
        this.comptes = comptes;
    }

    @Operation(summary = "La caisse peut-elle encaisser avec Xen ?")
    @GetMapping(APP_ROOT + "/xen/etat")
    public EtatXenDto etat() {
        return comptes.etat();
    }

    @Operation(summary = "Le QR qui règle le reste à payer d'une facture ; celui en cours est rendu tel quel")
    @PostMapping(APP_ROOT + "/factures/{idFacture}/xen")
    public PaiementXenDto demander(@PathVariable Long idFacture) {
        return paiements.demanderPourFacture(idFacture);
    }

    @Operation(summary = "Où en est un paiement Xen")
    @GetMapping(APP_ROOT + "/xen/paiements/{id}")
    public PaiementXenDto suivre(@PathVariable Long id) {
        return paiements.suivre(id);
    }

    @Operation(summary = "Retire un QR ; si le client vient de payer, la réponse dit PAYE")
    @DeleteMapping(APP_ROOT + "/xen/paiements/{id}")
    public PaiementXenDto annuler(@PathVariable Long id) {
        return paiements.annuler(id);
    }

    @Operation(summary = "Le compte Xen du commerce : solde et derniers mouvements")
    @GetMapping(APP_ROOT + "/xen/compte")
    public CompteXenDto compte() {
        return comptes.mien();
    }

    @Operation(summary = "Active Xen, ou change le numéro Xen du gérant")
    @PutMapping(APP_ROOT + "/xen/compte")
    public CompteXenDto activer(@RequestBody NumeroXenDto demande) {
        return comptes.activer(demande.numero());
    }

    @Operation(summary = "N'encaisse plus avec Xen ; l'argent du compte reste au gérant")
    @DeleteMapping(APP_ROOT + "/xen/compte")
    public CompteXenDto desactiver() {
        return comptes.desactiver();
    }

    @Operation(summary = "L'abonnement peut-il se payer avec Xen ?")
    @GetMapping(APP_ROOT + "/xen/abonnement")
    public Map<String, Boolean> abonnement() {
        return Map.of("payable", comptes.abonnementPayable());
    }

    @Operation(summary = "Payer l'abonnement du commerce avec Xen")
    @PostMapping(APP_ROOT + "/xen/abonnement")
    public PaiementXenDto payerLAbonnement(@RequestBody AbonnementXenDto demande) {
        return paiements.demanderPourAbonnement(demande.formule(), demande.numero());
    }

    @Operation(summary = "Le compte Xen de l'éditeur, qui reçoit les abonnements")
    @GetMapping(APP_ROOT + "/plateforme/xen")
    public CompteXenDto editeur() {
        return comptes.editeur();
    }

    @Operation(summary = "Fixe le numéro Xen de l'éditeur")
    @PutMapping(APP_ROOT + "/plateforme/xen")
    public CompteXenDto activerEditeur(@RequestBody NumeroXenDto demande) {
        return comptes.activerEditeur(demande.numero());
    }
}
