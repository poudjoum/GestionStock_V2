package com.jumpy.tech.gestionstock.gestiondestock.abonnement;

import com.jumpy.tech.gestionstock.gestiondestock.entities.Entreprise;
import com.jumpy.tech.gestionstock.gestiondestock.repository.EntrepriseRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/**
 * Chaque matin, prevenir les commerces dont l'echeance approche ou est passee.
 *
 * Un rappel par palier — trente jours, sept jours, la veille, le retard, la fermeture — et jamais
 * deux fois le meme : le palier envoye est note sur le commerce avec l'echeance qu'il concernait.
 * Un paiement reporte l'echeance et remet les rappels a zero.
 *
 * Par paliers plutot que par jours exacts : si la tache ne passe pas un matin — un redemarrage, une
 * panne —, le rappel part le lendemain au lieu d'etre perdu.
 */
@Component
@Slf4j
public class RappelsDEcheance {

    private final EntrepriseRepository entrepriseRepository;
    private final Abonnements abonnements;
    private final ZoneId fuseau;

    public RappelsDEcheance(EntrepriseRepository entrepriseRepository, Abonnements abonnements,
                            @org.springframework.beans.factory.annotation.Value("${app.fuseauHoraire:Africa/Douala}")
                            String fuseau) {
        this.entrepriseRepository = entrepriseRepository;
        this.abonnements = abonnements;
        this.fuseau = ZoneId.of(fuseau);
    }

    @Scheduled(cron = "${app.rappels.cron:0 0 8 * * *}", zone = "${app.fuseauHoraire:Africa/Douala}")
    public void passageQuotidien() {
        envoyer(LocalDate.now(fuseau));
    }

    /** Les rappels du jour ; rend le nombre envoye. */
    @Transactional
    public int envoyer(LocalDate aujourdhui) {
        int envoyes = 0;
        for (Entreprise entreprise : entrepriseRepository.findAll()) {
            if (!entreprise.isActivee() || entreprise.isSuspendue() || entreprise.getAbonnementEcheance() == null) {
                continue;
            }
            String palier = palier(entreprise, aujourdhui);
            if (palier == null) {
                continue;
            }
            String marque = entreprise.getAbonnementEcheance() + "/" + palier;
            if (marque.equals(entreprise.getRappelEnvoye())) {
                continue;
            }
            try {
                prevenir(entreprise, palier, aujourdhui);
                entreprise.setRappelEnvoye(marque);
                entrepriseRepository.save(entreprise);
                envoyes++;
            } catch (RuntimeException echec) {
                // Un commerce qui echoue ne prive pas les autres de leur rappel.
                log.warn("Rappel d'échéance non envoyé à {} : {}", entreprise.getNom(), echec.getMessage());
            }
        }
        if (envoyes > 0) {
            log.info("{} rappel(s) d'échéance envoyé(s)", envoyes);
        }
        return envoyes;
    }

    /** Le palier ou se trouve ce commerce aujourd'hui ; nul s'il n'y a rien a dire. */
    static String palier(Entreprise entreprise, LocalDate aujourdhui) {
        long jours = ChronoUnit.DAYS.between(aujourdhui, entreprise.getAbonnementEcheance());
        if (jours < -Entreprise.JOURS_DE_GRACE) {
            return "ferme";
        }
        if (jours < 0) {
            return "retard";
        }
        if (jours <= 1) {
            return "J1";
        }
        if (jours <= 7) {
            return "J7";
        }
        if (jours <= 30) {
            return "J30";
        }
        return null;
    }

    private void prevenir(Entreprise entreprise, String palier, LocalDate aujourdhui) {
        String echeance = entreprise.getAbonnementEcheance().format(Abonnements.DATE);
        String fin = entreprise.finDeGrace().format(Abonnements.DATE);
        boolean offert = entreprise.getFormule() == null;
        String tarifs = abonnements.tarifsEnClair(abonnements.reglagesBruts());
        String suite = tarifs.isEmpty() ? "" : " " + tarifs;
        switch (palier) {
            case "ferme" -> abonnements.prevenirLesGerants(entreprise, "Accès fermé",
                    "L'abonnement de « " + entreprise.getNom() + " » a expiré le " + echeance
                            + " et l'accès est désormais fermé. Vos données sont conservées : réglez votre "
                            + "abonnement pour le rouvrir." + suite, palier + ":" + entreprise.getAbonnementEcheance());
            case "retard" -> abonnements.prevenirLesGerants(entreprise, "Abonnement échu",
                    "L'abonnement de « " + entreprise.getNom() + " » a expiré le " + echeance
                            + ". Vous pouvez encore travailler jusqu'au " + fin
                            + " ; l'accès sera fermé ensuite si le paiement n'est pas reçu." + suite, palier + ":" + entreprise.getAbonnementEcheance());
            default -> {
                long jours = ChronoUnit.DAYS.between(aujourdhui, entreprise.getAbonnementEcheance());
                String quand = jours <= 0 ? "aujourd'hui" : jours == 1 ? "demain" : "dans " + jours + " jours";
                String debut = offert
                        ? "Votre année offerte se termine " + quand + " (le " + echeance + ")."
                        : "Votre abonnement arrive à échéance " + quand + " (le " + echeance + ").";
                abonnements.prevenirLesGerants(entreprise, "Échéance de l'abonnement",
                        debut + " Pensez à le régler pour continuer sans interruption." + suite, palier + ":" + entreprise.getAbonnementEcheance());
            }
        }
    }
}
