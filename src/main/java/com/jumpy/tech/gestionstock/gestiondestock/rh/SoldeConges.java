package com.jumpy.tech.gestionstock.gestiondestock.rh;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Les conges acquis, pris, et ce qu'il en reste, en jours ouvrables (Code du travail, articles 89 a 92).
 *
 * Un jour et demi par mois de service, deux jours de plus par an et par periode entiere de cinq ans de
 * service, deux jours de plus par an a une mere et par enfant de moins de six ans. Les jours en plus
 * s'acquierent a la date anniversaire de l'embauche.
 */
public record SoldeConges(BigDecimal acquis, BigDecimal pris, BigDecimal solde, LocalDate ouvertLe) {

    private static final BigDecimal JOURS_PAR_MOIS = BigDecimal.valueOf(26);

    public static SoldeConges au(LocalDate jour, Employe e, List<CongeEmploye> conges, BigDecimal parMois) {
        LocalDate arret = e.getSortie() != null && e.getSortie().isBefore(jour) ? e.getSortie() : jour;
        LocalDate depart = e.getCongesRepriseLe() == null ? e.getEmbauche() : e.getCongesRepriseLe();
        BigDecimal acquis = e.getCongesReprise() == null ? BigDecimal.ZERO : e.getCongesReprise();
        BigDecimal pris = BigDecimal.ZERO;
        BigDecimal horsService = BigDecimal.ZERO;
        for (CongeEmploye c : conges) {
            if (c.isAnnule() || c.getDebut().isBefore(depart)) {
                continue;
            }
            // Un conge deja pose compte tout de suite, meme a venir : on ne promet pas deux fois un jour.
            if (c.getType() == TypeConge.ANNUEL) {
                pris = pris.add(c.getJours());
            } else if (c.getType().horsService()) {
                horsService = horsService.add(c.joursEntre(depart, arret));
            }
        }
        if (!arret.isBefore(depart)) {
            // Le dernier jour travaille compte : un mois plein va du 1er au 30.
            BigDecimal mois = BigDecimal.valueOf(ChronoUnit.MONTHS.between(depart, arret.plusDays(1)))
                    .subtract(horsService.divide(JOURS_PAR_MOIS, 4, RoundingMode.HALF_UP)).max(BigDecimal.ZERO);
            acquis = acquis.add(mois.multiply(parMois));
            int annees = Period.between(e.getEmbauche(), arret).getYears();
            for (int annee = 1; annee <= annees; annee++) {
                LocalDate anniversaire = e.getEmbauche().plusYears(annee);
                if (anniversaire.isAfter(depart)) {
                    acquis = acquis.add(BigDecimal.valueOf(2L * (annee / 5) + 2L * jeunesEnfants(e, anniversaire)));
                }
            }
        }
        acquis = acquis.setScale(1, RoundingMode.HALF_UP);
        // On part en conge apres un an de service ; avant, les jours s'accumulent.
        return new SoldeConges(acquis, pris, acquis.subtract(pris), e.getEmbauche().plusYears(1));
    }

    private static long jeunesEnfants(Employe e, LocalDate jour) {
        return e.getSexe() != Sexe.F ? 0 : e.getEnfants().stream()
                .filter(n -> !n.isAfter(jour) && n.plusYears(6).isAfter(jour)).count();
    }
}
