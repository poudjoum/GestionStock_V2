package com.jumpy.tech.gestionstock.gestiondestock.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionsDeCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.CategorieDepense;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.CategorieDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.Comptes;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.FacturesFournisseurs;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.AFacturerDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.CompteDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.ComptesDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.FactureFournisseurDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.FacturesDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.OperationDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.ReglementFournisseurDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.ReleveDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.RepriseDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.ReversementDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.TiroirOuvertDto;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import static com.jumpy.tech.gestionstock.gestiondestock.utils.Constants.APP_ROOT;

/** Les comptes du commerce et ses fournisseurs : l'administrateur et le comptable, dans la chaine de securite. */
@RestController
@Tag(name = "Comptes et fournisseurs", description = "Soldes, relevés, factures à payer et retenues à la source")
public class TresorerieController {

    private static final String RACINE = APP_ROOT + "/tresorerie";

    private final Comptes comptes;
    private final FacturesFournisseurs factures;
    private final SessionsDeCaisse caisses;

    public TresorerieController(Comptes comptes, FacturesFournisseurs factures, SessionsDeCaisse caisses) {
        this.comptes = comptes;
        this.factures = factures;
        this.caisses = caisses;
    }

    @Operation(summary = "Les comptes et leur solde du jour, et l'argent qui n'est rattaché à aucun")
    @GetMapping(RACINE + "/comptes")
    public ComptesDto comptes() {
        return comptes.lister();
    }

    @PostMapping(RACINE + "/comptes")
    public CompteDto ouvrir(@RequestBody CompteDto compte) {
        return comptes.enregistrer(null, compte);
    }

    @PutMapping(RACINE + "/comptes/{id}")
    public CompteDto corriger(@PathVariable Long id, @RequestBody CompteDto compte) {
        return comptes.enregistrer(id, compte);
    }

    @PostMapping(RACINE + "/comptes/{id}/fermeture")
    public ResponseEntity<Void> fermer(@PathVariable Long id) {
        comptes.fermer(id, true);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(RACINE + "/comptes/{id}/reouverture")
    public ResponseEntity<Void> rouvrir(@PathVariable Long id) {
        comptes.fermer(id, false);
        return ResponseEntity.noContent().build();
    }

    @GetMapping(RACINE + "/comptes/{id}/releve")
    public ReleveDto releve(@PathVariable Long id, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
                            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin) {
        return comptes.releve(id, debut, fin);
    }

    @Operation(summary = "Un transfert entre comptes, un apport, un retrait, un versement à l'État, une correction")
    @PostMapping(RACINE + "/operations")
    public OperationDto noter(@RequestBody OperationDto operation) {
        return comptes.noter(operation);
    }

    @DeleteMapping(RACINE + "/operations/{id}")
    public ResponseEntity<Void> retirer(@PathVariable Long id) {
        comptes.retirer(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping(RACINE + "/categories")
    public List<CategorieDto> categories() {
        return Arrays.stream(CategorieDepense.values()).filter(c -> c != CategorieDepense.SALAIRES)
                .map(c -> new CategorieDto(c, c.libelle(), c.charge())).toList();
    }

    @GetMapping(RACINE + "/tiroirs")
    public List<TiroirOuvertDto> tiroirs() {
        return caisses.tiroirsOuverts();
    }

    @Operation(summary = "Ce qui est dû aux fournisseurs, la marchandise reçue sans facture et les retenues à verser")
    @GetMapping(RACINE + "/factures")
    public FacturesDto factures(@RequestParam(defaultValue = "false") boolean payees) {
        return factures.lister(payees);
    }

    @GetMapping(RACINE + "/factures/{id}")
    public FactureFournisseurDto facture(@PathVariable Long id) {
        return factures.lire(id);
    }

    @PostMapping(RACINE + "/factures")
    public FactureFournisseurDto noterFacture(@RequestBody FactureFournisseurDto facture) {
        return factures.enregistrer(null, facture);
    }

    @PutMapping(RACINE + "/factures/{id}")
    public FactureFournisseurDto corrigerFacture(@PathVariable Long id, @RequestBody FactureFournisseurDto facture) {
        return factures.enregistrer(id, facture);
    }

    @DeleteMapping(RACINE + "/factures/{id}")
    public ResponseEntity<Void> supprimerFacture(@PathVariable Long id) {
        factures.supprimer(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(RACINE + "/factures/{id}/reglements")
    public FactureFournisseurDto payer(@PathVariable Long id, @RequestBody ReglementFournisseurDto reglement) {
        return factures.payer(id, reglement);
    }

    @DeleteMapping(RACINE + "/factures/{id}/reglements/{idReglement}")
    public FactureFournisseurDto retirerPaiement(@PathVariable Long id, @PathVariable Long idReglement) {
        return factures.retirerPaiement(id, idReglement);
    }

    @GetMapping(RACINE + "/commandes/{id}/proposition")
    public AFacturerDto proposition(@PathVariable Long id) {
        return factures.proposer(id);
    }

    @Operation(summary = "Les commandes déjà reçues : payées avant le suivi des comptes, ou encore dues")
    @PostMapping(RACINE + "/reprise")
    public FacturesDto reprendre(@RequestBody RepriseDto reprise) {
        return factures.reprendre(reprise);
    }

    @Operation(summary = "Verse aux impôts la retenue gardée sur les paiements d'un mois")
    @PostMapping(RACINE + "/retenues")
    public FacturesDto reverser(@RequestBody ReversementDto reversement) {
        return factures.reverser(reversement);
    }
}
