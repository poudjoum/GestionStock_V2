package com.jumpy.tech.gestionstock.gestiondestock.paie;

import com.jumpy.tech.gestionstock.gestiondestock.config.security.Cloisonnement;
import com.jumpy.tech.gestionstock.gestiondestock.exception.ErrorCodes;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.BaremeDto;
import com.jumpy.tech.gestionstock.gestiondestock.promotion.Calendrier;
import com.jumpy.tech.gestionstock.gestiondestock.repository.BaremePaieRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.util.List;

/** Le bareme en vigueur a une date. L'editeur en enregistre un nouveau quand la loi change. */
@Service
public class Baremes {

    private final BaremePaieRepository baremes;
    private final ObjectMapper json;
    private final Cloisonnement cloisonnement;
    private final Calendrier calendrier;

    public Baremes(BaremePaieRepository baremes, ObjectMapper json, Cloisonnement cloisonnement, Calendrier calendrier) {
        this.baremes = baremes;
        this.json = json;
        this.cloisonnement = cloisonnement;
        this.calendrier = calendrier;
    }

    public Bareme au(LocalDate jour) {
        return baremes.findFirstByEffetLeLessThanEqualOrderByEffetLeDesc(jour)
                .map(b -> json.readValue(b.getContenu(), Bareme.class)).orElseGet(Bareme::parDefaut);
    }

    /** Celui d'une date, ou celui d'aujourd'hui. */
    @Transactional(readOnly = true)
    public BaremeDto lire(LocalDate effet) {
        exigerLEditeur();
        LocalDate jour = effet == null ? calendrier.aujourdhui() : effet;
        BaremePaie b = baremes.findFirstByEffetLeLessThanEqualOrderByEffetLeDesc(jour).orElse(null);
        List<LocalDate> effets = baremes.findAllByOrderByEffetLeDesc().stream().map(BaremePaie::getEffetLe).toList();
        return b == null ? new BaremeDto(null, "Barème livré avec l'application", Bareme.parDefaut(), effets)
                : new BaremeDto(b.getEffetLe(), b.getNote(), json.readValue(b.getContenu(), Bareme.class), effets);
    }

    /** Enregistre un bareme ; a une date deja connue, il le remplace. Les paies validees ne bougent pas. */
    @Transactional
    public BaremeDto enregistrer(BaremeDto d) {
        exigerLEditeur();
        if (d.effetLe() == null || d.bareme() == null || d.effetLe().getDayOfMonth() != 1) {
            throw new InvalidEntityException("Un barème prend effet le premier d'un mois", ErrorCodes.PAIE_NOT_VALID,
                    List.of("Choisissez le mois à partir duquel il s'applique"));
        }
        d.bareme().verifier();
        BaremePaie b = baremes.findByEffetLe(d.effetLe()).orElseGet(BaremePaie::new);
        b.setEffetLe(d.effetLe());
        b.setNote(d.note() == null || d.note().length() <= 300 ? d.note() : d.note().substring(0, 300));
        b.setContenu(json.writeValueAsString(d.bareme()));
        baremes.saveAndFlush(b);
        return lire(d.effetLe());
    }

    private void exigerLEditeur() {
        if (!cloisonnement.estSuperAdmin()) {
            throw new AccessDeniedException("Seul l'éditeur tient le barème");
        }
    }
}
