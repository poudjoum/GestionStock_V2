package com.jumpy.tech.gestionstock.gestiondestock.config.security;

import com.jumpy.tech.gestionstock.gestiondestock.exception.AccesRefuseException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.ErrorCodes;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Freine qui essaie des mots de passe : la connexion du personnel, celle des clients fidelite, le
 * rafraichissement des jetons.
 *
 * Trois compteurs d'echecs, et non un seul, parce qu'un seul se retourne contre les utilisateurs :
 * <ul>
 *   <li><b>identifiant + adresse</b> — le cas courant, quelqu'un qui s'acharne sur un compte depuis
 *   un poste. Bloque vite, et ne gene que lui ;</li>
 *   <li><b>adresse</b> — un poste qui essaie des comptes au hasard. Plus large, pour ne pas bloquer
 *   un magasin entier derriere la meme box parce que trois caissiers se sont trompes ;</li>
 *   <li><b>identifiant</b> — une attaque repartie sur de nombreuses adresses. Tres large : un
 *   verrou par compte serait sinon l'arme ideale pour empecher un gerant d'entrer, en tapant
 *   expres de faux mots de passe a son nom.</li>
 * </ul>
 *
 * Un compte bloque reste bloque le temps de la fenetre, puis repart de zero ; une connexion
 * reussie efface les echecs de son identifiant et de son poste. Les compteurs vivent en memoire :
 * un redemarrage les remet a zero, ce qui ne donne a l'attaquant que quelques essais de plus.
 */
@Component
@Slf4j
public class LimiteurDeTentatives {

    static final int ECHECS_PAR_COMPTE_ET_POSTE = 5;
    static final int ECHECS_PAR_POSTE = 30;
    static final int ECHECS_PAR_COMPTE = 50;
    static final Duration FENETRE = Duration.ofMinutes(15);

    private final Map<String, Compteur> compteurs = new ConcurrentHashMap<>();
    private Clock horloge = Clock.systemUTC();

    /** Pour les tests : avancer le temps sans attendre un quart d'heure. */
    void regler(Clock horloge) {
        this.horloge = horloge;
    }

    /**
     * Refuse d'aller plus loin si ce couple, ce poste ou ce compte a epuise ses essais.
     *
     * @param espace « personnel », « fidelite », « rafraichissement » : les compteurs ne se melangent pas
     */
    public void verifier(String espace, String identifiant, String adresse) {
        Instant maintenant = horloge.instant();
        for (String cle : cles(espace, identifiant, adresse)) {
            Compteur c = compteurs.get(cle);
            if (c != null && c.bloque(maintenant, plafond(cle))) {
                long secondes = Duration.between(maintenant, c.debut.plus(FENETRE)).getSeconds();
                long minutes = Math.max(1, (secondes + 59) / 60);
                throw new AccesRefuseException(
                        "Trop de tentatives de connexion. Réessayez dans " + minutes + " minute" + (minutes > 1 ? "s" : "") + ".",
                        ErrorCodes.TROP_DE_TENTATIVES, List.of(), 429);
            }
        }
    }

    /** Un echec de plus pour ce couple, ce poste et ce compte. */
    public void echec(String espace, String identifiant, String adresse) {
        Instant maintenant = horloge.instant();
        for (String cle : cles(espace, identifiant, adresse)) {
            Compteur c = compteurs.compute(cle, (k, ancien) ->
                    ancien == null || ancien.expire(maintenant) ? new Compteur(maintenant) : ancien);
            int total = c.ajouter();
            if (total == plafond(cle)) {
                // Une fois, au moment ou le seuil est franchi : le journal ne se remplit pas d'un
                // message par tentative.
                log.warn("Connexions bloquées pour {} min : {} échecs sur {}", FENETRE.toMinutes(), total, cle);
            }
        }
    }

    /** Une connexion reussie : ce compte et ce poste repartent de zero. */
    public void succes(String espace, String identifiant, String adresse) {
        String[] cles = cles(espace, identifiant, adresse);
        compteurs.remove(cles[0]);
        compteurs.remove(cles[1]);
        // Le compteur par compte reste : une connexion reussie depuis un autre poste ne doit pas
        // effacer une attaque repartie toujours en cours.
    }

    /** Les compteurs expires, retires de temps en temps pour que la memoire ne grossisse pas. */
    @Scheduled(fixedDelay = 600_000)
    public void oublierLesAnciens() {
        Instant maintenant = horloge.instant();
        compteurs.entrySet().removeIf(e -> e.getValue().expire(maintenant));
    }

    private static String[] cles(String espace, String identifiant, String adresse) {
        String id = identifiant == null ? "?" : identifiant.trim().toLowerCase(Locale.ROOT);
        String ip = adresse == null ? "?" : adresse;
        return new String[]{espace + "|compte-poste|" + id + "|" + ip, espace + "|poste|" + ip, espace + "|compte|" + id};
    }

    private static int plafond(String cle) {
        if (cle.contains("|compte-poste|")) {
            return ECHECS_PAR_COMPTE_ET_POSTE;
        }
        return cle.contains("|poste|") ? ECHECS_PAR_POSTE : ECHECS_PAR_COMPTE;
    }

    private static final class Compteur {
        private final Instant debut;
        private int echecs;

        Compteur(Instant debut) {
            this.debut = debut;
        }

        synchronized int ajouter() {
            return ++echecs;
        }

        synchronized boolean bloque(Instant maintenant, int plafond) {
            return !expire(maintenant) && echecs >= plafond;
        }

        boolean expire(Instant maintenant) {
            return !maintenant.isBefore(debut.plus(FENETRE));
        }
    }
}
