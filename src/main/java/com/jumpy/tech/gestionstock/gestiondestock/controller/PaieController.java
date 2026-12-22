package com.jumpy.tech.gestionstock.gestiondestock.controller;

import com.jumpy.tech.gestionstock.gestiondestock.entities.Entreprise;
import com.jumpy.tech.gestionstock.gestiondestock.paie.Baremes;
import com.jumpy.tech.gestionstock.gestiondestock.paie.ClasseurPaie;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.AvanceDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.BaremeDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.BulletinDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.ElementsDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.MoisDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.PeriodeDetailDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.PeriodeDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.ReglagesDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.RemunerationDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.SalaireEmployeDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.VersementDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.Paies;
import com.jumpy.tech.gestionstock.gestiondestock.paie.Salaires;
import com.jumpy.tech.gestionstock.gestiondestock.rh.OptionRh;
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
import java.util.List;

import static com.jumpy.tech.gestionstock.gestiondestock.utils.Constants.APP_ROOT;

/** La paie : reservee a l'administrateur et au comptable, dans la chaine de securite. */
@RestController
@Tag(name = "Paie", description = "Salaires, avances, bulletins, versements et déclarations")
public class PaieController {

    private static final String CLASSEUR = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final Salaires salaires;
    private final Paies paies;
    private final Baremes baremes;
    private final ClasseurPaie classeur;
    private final OptionRh option;

    public PaieController(Salaires salaires, Paies paies, Baremes baremes, ClasseurPaie classeur, OptionRh option) {
        this.salaires = salaires;
        this.paies = paies;
        this.baremes = baremes;
        this.classeur = classeur;
        this.option = option;
    }

    @GetMapping(APP_ROOT + "/paie/reglages")
    public ReglagesDto reglages() {
        return salaires.reglages();
    }

    @PutMapping(APP_ROOT + "/paie/reglages")
    public ReglagesDto regler(@RequestBody ReglagesDto reglages) {
        return salaires.regler(reglages);
    }

    @Operation(summary = "Le salaire d'un employé, ses avances et ses bulletins")
    @GetMapping(APP_ROOT + "/paie/employes/{id}")
    public SalaireEmployeDto salaire(@PathVariable Long id) {
        return salaires.lire(id);
    }

    @Operation(summary = "Fixe le salaire à partir d'un mois")
    @PostMapping(APP_ROOT + "/paie/employes/{id}/remunerations")
    public SalaireEmployeDto remunerer(@PathVariable Long id, @RequestBody RemunerationDto remuneration) {
        return salaires.remunerer(id, remuneration);
    }

    @DeleteMapping(APP_ROOT + "/paie/employes/{id}/remunerations/{idRemuneration}")
    public SalaireEmployeDto retirerRemuneration(@PathVariable Long id, @PathVariable Long idRemuneration) {
        return salaires.retirerRemuneration(id, idRemuneration);
    }

    @Operation(summary = "Note un acompte ou une avance déjà remis à l'employé")
    @PostMapping(APP_ROOT + "/paie/employes/{id}/avances")
    public SalaireEmployeDto avancer(@PathVariable Long id, @RequestBody AvanceDto avance) {
        return salaires.avancer(id, avance);
    }

    @DeleteMapping(APP_ROOT + "/paie/avances/{id}")
    public SalaireEmployeDto annulerAvance(@PathVariable Long id) {
        return salaires.annulerAvance(id);
    }

    @GetMapping(APP_ROOT + "/paie/periodes")
    public List<PeriodeDto> periodes() {
        return paies.lister();
    }

    @Operation(summary = "Prépare la paie d'un mois, en brouillon")
    @PostMapping(APP_ROOT + "/paie/periodes")
    public PeriodeDetailDto preparer(@RequestBody MoisDto mois) {
        return paies.preparer(mois.mois());
    }

    @GetMapping(APP_ROOT + "/paie/periodes/{id}")
    public PeriodeDetailDto periode(@PathVariable Long id) {
        return paies.ouvrir(id);
    }

    @GetMapping(APP_ROOT + "/paie/periodes/{id}/bulletins")
    public List<BulletinDto> bulletins(@PathVariable Long id) {
        return paies.bulletins(id);
    }

    @PostMapping(APP_ROOT + "/paie/periodes/{id}/calcul")
    public PeriodeDetailDto recalculer(@PathVariable Long id) {
        return paies.recalculer(id);
    }

    @Operation(summary = "Fige les bulletins du mois")
    @PostMapping(APP_ROOT + "/paie/periodes/{id}/validation")
    public PeriodeDetailDto valider(@PathVariable Long id) {
        return paies.valider(id);
    }

    @PostMapping(APP_ROOT + "/paie/periodes/{id}/reouverture")
    public PeriodeDetailDto rouvrir(@PathVariable Long id) {
        return paies.rouvrir(id);
    }

    @DeleteMapping(APP_ROOT + "/paie/periodes/{id}")
    public void supprimer(@PathVariable Long id) {
        paies.supprimer(id);
    }

    @Operation(summary = "Note le même versement pour tous les salaires encore impayés du mois")
    @PostMapping(APP_ROOT + "/paie/periodes/{id}/versement")
    public PeriodeDetailDto verserTout(@PathVariable Long id, @RequestBody VersementDto versement) {
        return paies.verserTout(id, versement);
    }

    @GetMapping(APP_ROOT + "/paie/bulletins/{id}")
    public BulletinDto bulletin(@PathVariable Long id) {
        return paies.bulletin(id);
    }

    @Operation(summary = "Les heures supplémentaires et les primes du mois")
    @PutMapping(APP_ROOT + "/paie/bulletins/{id}/elements")
    public BulletinDto saisir(@PathVariable Long id, @RequestBody ElementsDto elements) {
        return paies.saisir(id, elements);
    }

    @PutMapping(APP_ROOT + "/paie/bulletins/{id}/versement")
    public PeriodeDetailDto verser(@PathVariable Long id, @RequestBody VersementDto versement) {
        return paies.verser(id, versement);
    }

    @DeleteMapping(APP_ROOT + "/paie/bulletins/{id}/versement")
    public PeriodeDetailDto retirerVersement(@PathVariable Long id) {
        return paies.retirerVersement(id);
    }

    @Operation(summary = "Le livre de paie, la CNPS et les sommes à déclarer, en classeur Excel")
    @GetMapping(value = APP_ROOT + "/paie/periodes/{id}/classeur.xlsx", produces = CLASSEUR)
    public ResponseEntity<byte[]> classeur(@PathVariable Long id) {
        Entreprise entreprise = option.exiger();
        PeriodeDetailDto periode = paies.ouvrir(id);
        byte[] octets = classeur.ecrire(entreprise.getNom(), salaires.reglages().numeroEmployeur(), periode, paies.bulletins(id));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("Paie_" + periode.periode().mois().toString().substring(0, 7) + ".xlsx").build().toString())
                .contentType(MediaType.parseMediaType(CLASSEUR))
                .body(octets);
    }

    // --- L'editeur ----------------------------------------------------------------------------

    @Operation(summary = "Le barème légal en vigueur à une date, ou aujourd'hui")
    @GetMapping(APP_ROOT + "/plateforme/bareme-paie")
    public BaremeDto bareme(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate effet) {
        return baremes.lire(effet);
    }

    @PutMapping(APP_ROOT + "/plateforme/bareme-paie")
    public BaremeDto enregistrerBareme(@RequestBody BaremeDto bareme) {
        return baremes.enregistrer(bareme);
    }
}
