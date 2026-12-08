package com.jumpy.tech.gestionstock.gestiondestock.controller;

import com.jumpy.tech.gestionstock.gestiondestock.caisse.JournalDeCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.ClotureDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.EncaissementDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.JournalDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.MouvementDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.OuvertureDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.RapportDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.ReglagesDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.SessionDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.ValidationDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionsDeCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.entities.StatutSessionCaisse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;

import java.time.LocalDate;

import static com.jumpy.tech.gestionstock.gestiondestock.utils.Constants.APP_ROOT;

/**
 * Les tiroirs de caisse.
 *
 * `courante` designe toujours le tiroir ouvert du compte connecte : le caissier n'a pas a
 * connaitre un identifiant pour encaisser, sortir de l'argent ou fermer.
 */
@RestController
@RequestMapping("/" + APP_ROOT + "/caisse")
@Tag(name = "Caisse", description = "Sessions de caisse : ouverture, mouvements, cloture, validation")
public class SessionCaisseController {

    private final SessionsDeCaisse sessions;
    private final JournalDeCaisse journal;

    public SessionCaisseController(SessionsDeCaisse sessions, JournalDeCaisse journal) {
        this.sessions = sessions;
        this.journal = journal;
    }

    @PostMapping("/sessions")
    public ResponseEntity<SessionDto> ouvrir(@RequestBody OuvertureDto demande) {
        return ResponseEntity.ok(sessions.ouvrir(demande));
    }

    /** 204 quand le compte n'a pas de tiroir ouvert : ce n'est pas une erreur, c'est l'etat du matin. */
    @GetMapping("/sessions/courante")
    public ResponseEntity<SessionDto> courante() {
        return sessions.maSessionOuverte().map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    /** Les ventes encaissees dans mon tiroir, sans total : la cloture reste a l'aveugle. */
    @GetMapping("/sessions/courante/encaissements")
    public ResponseEntity<List<EncaissementDto>> mesEncaissements() {
        return ResponseEntity.ok(sessions.mesEncaissements());
    }

    @PostMapping("/sessions/courante/mouvements")
    public ResponseEntity<MouvementDto> mouvement(@RequestBody MouvementDto demande) {
        return ResponseEntity.ok(sessions.enregistrerMouvement(demande));
    }

    @DeleteMapping("/sessions/courante/mouvements/{idMouvement}")
    public ResponseEntity<Void> supprimerMouvement(@PathVariable Long idMouvement) {
        sessions.supprimerMouvement(idMouvement);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/sessions/courante/cloture")
    public ResponseEntity<RapportDto> cloturer(@RequestBody ClotureDto demande) {
        return ResponseEntity.ok(sessions.cloturer(demande));
    }

    @GetMapping("/sessions")
    public ResponseEntity<Page<SessionDto>> rechercher(@RequestParam(required = false) StatutSessionCaisse statut,
                                                       @RequestParam(required = false) Long idSite,
                                                       @RequestParam(required = false) Long idCaissier,
                                                       Pageable pageable) {
        return ResponseEntity.ok(sessions.rechercher(statut, idSite, idCaissier, pageable));
    }

    @GetMapping("/sessions/{id}")
    public ResponseEntity<RapportDto> rapport(@PathVariable Long id) {
        return ResponseEntity.ok(sessions.rapport(id));
    }

    @PostMapping("/sessions/{id}/validation")
    public ResponseEntity<RapportDto> valider(@PathVariable Long id, @RequestBody ValidationDto demande) {
        return ResponseEntity.ok(sessions.valider(id, demande));
    }

    /** Le gerant ferme le tiroir d'un caissier parti sans le faire. */
    @PostMapping("/sessions/{id}/cloture")
    public ResponseEntity<RapportDto> cloturerALaPlace(@PathVariable Long id, @RequestBody ClotureDto demande) {
        return ResponseEntity.ok(sessions.cloturerALaPlace(id, demande));
    }

    /** Le rapport journalier : `?jour=2026-12-07`, aujourd'hui sans date ; tous les magasins sans `idSite`. */
    @GetMapping("/journal")
    public ResponseEntity<JournalDto> journal(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate jour,
            @RequestParam(required = false) Long idSite) {
        return ResponseEntity.ok(journal.journal(jour, idSite));
    }

    @GetMapping("/reglages")
    public ResponseEntity<ReglagesDto> reglages() {
        return ResponseEntity.ok(sessions.reglages());
    }

    @PutMapping("/reglages")
    public ResponseEntity<ReglagesDto> modifierReglages(@RequestBody ReglagesDto demande) {
        return ResponseEntity.ok(sessions.modifierReglages(demande));
    }
}
