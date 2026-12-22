package com.jumpy.tech.gestionstock.gestiondestock.controller;

import com.jumpy.tech.gestionstock.gestiondestock.rh.JoursOuvrables;
import com.jumpy.tech.gestionstock.gestiondestock.rh.OptionRh;
import com.jumpy.tech.gestionstock.gestiondestock.rh.Personnel;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.CongeDto;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.ContratDto;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.DemandeCongeDto;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.DossierDto;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.EmployeDto;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.EtatRhDto;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.MembreDto;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.SortieDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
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
import java.util.Map;

import static com.jumpy.tech.gestionstock.gestiondestock.utils.Constants.APP_ROOT;

/** Les employes, leurs contrats, leurs conges. Aucun montant ne passe par ici : voir PaieController. */
@RestController
@Tag(name = "Ressources humaines", description = "Dossiers des employés, contrats, congés et absences")
public class RhController {

    private final Personnel personnel;
    private final OptionRh option;

    public RhController(Personnel personnel, OptionRh option) {
        this.personnel = personnel;
        this.option = option;
    }

    @Operation(summary = "L'option RH et paie est-elle ouverte à ce commerce ?")
    @GetMapping(APP_ROOT + "/rh/etat")
    public EtatRhDto etat() {
        return new EtatRhDto(option.active());
    }

    @Operation(summary = "Les employés présents, ou ceux qui sont partis")
    @GetMapping(APP_ROOT + "/rh/employes")
    public List<EmployeDto> employes(@RequestParam(defaultValue = "false") boolean partis) {
        return personnel.lister(partis);
    }

    @GetMapping(APP_ROOT + "/rh/employes/{id}")
    public EmployeDto employe(@PathVariable Long id) {
        return personnel.fiche(id);
    }

    @Operation(summary = "Crée un dossier et son premier contrat")
    @PostMapping(APP_ROOT + "/rh/employes")
    public EmployeDto creer(@RequestBody DossierDto dossier, @RequestParam(required = false) Long compte) {
        return personnel.creer(dossier, compte);
    }

    @Operation(summary = "Les membres de l'équipe qui ont un compte mais pas de dossier d'employé")
    @GetMapping(APP_ROOT + "/rh/equipe")
    public List<MembreDto> equipeSansDossier() {
        return personnel.equipeSansDossier();
    }

    @Operation(summary = "Ce membre de l'équipe n'est pas un employé, ou l'est finalement")
    @PutMapping(APP_ROOT + "/rh/equipe/{idCompte}/ecarte")
    public void ecarter(@PathVariable Long idCompte, @RequestParam boolean valeur) {
        personnel.ecarter(idCompte, valeur);
    }

    @Operation(summary = "Relie un dossier existant au compte de la même personne")
    @PutMapping(APP_ROOT + "/rh/employes/{id}/compte/{idCompte}")
    public EmployeDto relier(@PathVariable Long id, @PathVariable Long idCompte) {
        return personnel.relier(id, idCompte);
    }

    @DeleteMapping(APP_ROOT + "/rh/employes/{id}/compte")
    public EmployeDto detacher(@PathVariable Long id) {
        return personnel.detacher(id);
    }

    @PutMapping(APP_ROOT + "/rh/employes/{id}")
    public EmployeDto modifier(@PathVariable Long id, @RequestBody DossierDto dossier) {
        return personnel.modifier(id, dossier);
    }

    @PostMapping(APP_ROOT + "/rh/employes/{id}/contrats")
    public EmployeDto ajouterContrat(@PathVariable Long id, @RequestBody ContratDto contrat) {
        return personnel.ajouterContrat(id, contrat);
    }

    @PutMapping(APP_ROOT + "/rh/employes/{id}/contrats/{idContrat}")
    public EmployeDto corrigerContrat(@PathVariable Long id, @PathVariable Long idContrat, @RequestBody ContratDto contrat) {
        return personnel.corrigerContrat(id, idContrat, contrat);
    }

    @PostMapping(APP_ROOT + "/rh/employes/{id}/sortie")
    public EmployeDto partir(@PathVariable Long id, @RequestBody SortieDto sortie) {
        return personnel.partir(id, sortie);
    }

    @DeleteMapping(APP_ROOT + "/rh/employes/{id}/sortie")
    public EmployeDto revenir(@PathVariable Long id) {
        return personnel.revenir(id);
    }

    @Operation(summary = "Les absences qui touchent une période")
    @GetMapping(APP_ROOT + "/rh/conges")
    public List<CongeDto> conges(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
                                 @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin) {
        return personnel.conges(debut, fin);
    }

    @PostMapping(APP_ROOT + "/rh/employes/{id}/conges")
    public CongeDto absenter(@PathVariable Long id, @RequestBody DemandeCongeDto demande) {
        return personnel.absenter(id, demande);
    }

    @DeleteMapping(APP_ROOT + "/rh/conges/{id}")
    public void annulerAbsence(@PathVariable Long id) {
        personnel.annulerAbsence(id);
    }

    @Operation(summary = "Combien de jours ouvrables entre deux dates, hors dimanches et jours fériés")
    @GetMapping(APP_ROOT + "/rh/jours-ouvrables")
    public Map<String, Integer> joursOuvrables(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin) {
        // Deux ans au plus : la boucle avance jour par jour, et ses bornes viennent de l'appelant.
        LocalDate borne = fin.isAfter(debut.plusYears(2)) ? debut.plusYears(2) : fin;
        return Map.of("jours", JoursOuvrables.entre(debut, borne));
    }
}
