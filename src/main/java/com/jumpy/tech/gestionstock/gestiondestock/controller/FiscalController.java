package com.jumpy.tech.gestionstock.gestiondestock.controller;

import com.jumpy.tech.gestionstock.gestiondestock.entities.Entreprise;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.Bilans;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.CategorieDepense;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.ClasseurBilan;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.Declarations;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.Depenses;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.BilanDto;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.CategorieDto;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.DepenseDto;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.EcheancierDto;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.EtatFiscalDto;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.FaiteDto;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.PeriodeBilan;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.ReglagesFiscauxDto;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.VentesConnuesDto;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.Fiscalite;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.OptionFiscale;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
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

/** Les impots et le bilan : reserves a l'administrateur et au comptable, dans la chaine de securite. */
@RestController
@Tag(name = "Impôts et bilans", description = "Dépenses, déclarations et bilan de gestion")
public class FiscalController {

    private static final String CLASSEUR = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final OptionFiscale option;
    private final Fiscalite fiscalite;
    private final Depenses depenses;
    private final Declarations declarations;
    private final Bilans bilans;
    private final ClasseurBilan classeur;

    public FiscalController(OptionFiscale option, Fiscalite fiscalite, Depenses depenses, Declarations declarations,
                            Bilans bilans, ClasseurBilan classeur) {
        this.option = option;
        this.fiscalite = fiscalite;
        this.depenses = depenses;
        this.declarations = declarations;
        this.bilans = bilans;
        this.classeur = classeur;
    }

    @Operation(summary = "L'option Impôts et bilans est-elle ouverte à ce commerce ?")
    @GetMapping(APP_ROOT + "/fiscal/etat")
    public EtatFiscalDto etat() {
        return new EtatFiscalDto(option.active());
    }

    @GetMapping(APP_ROOT + "/fiscal/reglages")
    public ReglagesFiscauxDto reglages() {
        return fiscalite.lire();
    }

    @PutMapping(APP_ROOT + "/fiscal/reglages")
    public ReglagesFiscauxDto regler(@RequestBody ReglagesFiscauxDto reglages) {
        return fiscalite.regler(reglages);
    }

    @Operation(summary = "Les ventes enregistrées avant un mois : depuis janvier, et l'année précédente")
    @GetMapping(APP_ROOT + "/fiscal/ventes-connues")
    public VentesConnuesDto ventesConnues(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate depuis) {
        return fiscalite.ventesConnues(depuis);
    }

    @GetMapping(APP_ROOT + "/fiscal/categories")
    public List<CategorieDto> categories() {
        return Arrays.stream(CategorieDepense.values()).map(c -> new CategorieDto(c, c.libelle(), c.charge())).toList();
    }

    @GetMapping(APP_ROOT + "/fiscal/depenses")
    public List<DepenseDto> depenses(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
                                     @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin) {
        return depenses.lister(debut, fin);
    }

    @PostMapping(APP_ROOT + "/fiscal/depenses")
    public DepenseDto noter(@RequestBody DepenseDto depense) {
        return depenses.enregistrer(null, depense);
    }

    @PutMapping(APP_ROOT + "/fiscal/depenses/{id}")
    public DepenseDto corriger(@PathVariable Long id, @RequestBody DepenseDto depense) {
        return depenses.enregistrer(id, depense);
    }

    @DeleteMapping(APP_ROOT + "/fiscal/depenses/{id}")
    public ResponseEntity<Void> supprimer(@PathVariable Long id) {
        depenses.supprimer(id);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Ce qu'il faut déclarer, pour quand, et combien")
    @GetMapping(APP_ROOT + "/fiscal/declarations")
    public EcheancierDto declarations() {
        return declarations.echeancier();
    }

    @Operation(summary = "Note une déclaration faite : ses montants se figent")
    @PostMapping(APP_ROOT + "/fiscal/declarations")
    public EcheancierDto noterFaite(@RequestBody FaiteDto faite) {
        return declarations.noterFaite(faite);
    }

    @DeleteMapping(APP_ROOT + "/fiscal/declarations/{id}")
    public EcheancierDto retirer(@PathVariable Long id) {
        return declarations.retirer(id);
    }

    @Operation(summary = "Le bilan de gestion du mois, du trimestre ou de l'année où tombe ce jour")
    @GetMapping(APP_ROOT + "/fiscal/bilan")
    public BilanDto bilan(@RequestParam PeriodeBilan periode,
                          @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate jour) {
        return bilans.dresser(periode, jour);
    }

    @Operation(summary = "Le bilan, les dépenses et les déclarations, en classeur Excel pour le comptable")
    @GetMapping(value = APP_ROOT + "/fiscal/bilan.xlsx", produces = CLASSEUR)
    public ResponseEntity<byte[]> classeur(@RequestParam PeriodeBilan periode,
                                           @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate jour) {
        Entreprise entreprise = option.exiger();
        BilanDto bilan = bilans.dresser(periode, jour);
        byte[] octets = classeur.ecrire(entreprise.getNom(), bilan, depenses.lister(bilan.debut(), bilan.fin()),
                declarations.echeancier().declarations().stream()
                        .filter(d -> !d.fin().isBefore(bilan.debut()) && !d.debut().isAfter(bilan.fin())).toList());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("Bilan_" + bilan.debut() + "_" + bilan.fin() + ".xlsx").build().toString())
                .contentType(MediaType.parseMediaType(CLASSEUR))
                .body(octets);
    }
}
