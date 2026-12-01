package com.jumpy.tech.gestionstock.gestiondestock.abonnement;

import com.jumpy.tech.gestionstock.gestiondestock.abonnement.AbonnementDtos.InscriptionFaiteDto;
import com.jumpy.tech.gestionstock.gestiondestock.abonnement.AbonnementDtos.InscriptionLibreDto;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Adresse;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ERole;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Entreprise;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Utilisateur;
import com.jumpy.tech.gestionstock.gestiondestock.exception.AccesRefuseException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.EntityNotFoundException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.ErrorCodes;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import com.jumpy.tech.gestionstock.gestiondestock.repository.EntrepriseRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.RoleRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.UtilisateurRepository;
import com.jumpy.tech.gestionstock.gestiondestock.service.NotificationService;
import com.jumpy.tech.gestionstock.gestiondestock.service.SiteService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Un commercant inscrit son commerce lui-meme, depuis le lien de l'application.
 *
 * Il en sort avec un commerce, son magasin principal et un compte d'administrateur, et se connecte
 * aussitot pour le configurer. Le commerce nait « en attente » : l'editeur l'active, et c'est
 * alors seulement qu'il vend. L'annee offerte court des l'inscription.
 *
 * Le formulaire est ouvert a tous : il porte un piege a robots, et une meme adresse ne peut pas
 * inscrire plus de quelques commerces par heure.
 */
@Service
@Slf4j
public class InscriptionLibre {

    /** Par adresse et par heure : assez pour une erreur et un second essai, pas pour un robot. */
    static final int INSCRIPTIONS_PAR_HEURE = 5;
    private static final Duration FENETRE = Duration.ofHours(1);
    private static final Pattern COURRIEL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern IDENTIFIANT = Pattern.compile("^[A-Za-z0-9._-]{3,50}$");

    private final EntrepriseRepository entrepriseRepository;
    private final UtilisateurRepository utilisateurRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder encodeur;
    private final SiteService sites;
    private final NotificationService notifications;
    private final String adressePublique;
    private final Map<String, Deque<Instant>> recentes = new ConcurrentHashMap<>();
    private Clock horloge = Clock.systemDefaultZone();

    public InscriptionLibre(EntrepriseRepository entrepriseRepository,
                            UtilisateurRepository utilisateurRepository,
                            RoleRepository roleRepository,
                            PasswordEncoder encodeur,
                            SiteService sites,
                            NotificationService notifications,
                            @Value("${app.adressePublique:}") String adressePublique) {
        this.entrepriseRepository = entrepriseRepository;
        this.utilisateurRepository = utilisateurRepository;
        this.roleRepository = roleRepository;
        this.encodeur = encodeur;
        this.sites = sites;
        this.notifications = notifications;
        this.adressePublique = adressePublique;
    }

    /** Pour les tests : avancer le temps sans attendre une heure. */
    void regler(Clock horloge) {
        this.horloge = horloge;
    }

    @Transactional
    public InscriptionFaiteDto inscrire(InscriptionLibreDto saisie, String adresseIp) {
        limiter(adresseIp);
        if (saisie == null) {
            throw new InvalidEntityException("Le formulaire est vide", ErrorCodes.INSCRIPTION_NOT_VALID);
        }
        // Le piege : un champ cache que seul un automate remplit. Le message reste generique, pour
        // ne pas lui apprendre ce qui l'a trahi.
        if (StringUtils.hasText(saisie.siteWeb())) {
            log.warn("Inscription refusee : piege a robots rempli depuis {}", adresseIp);
            throw new InvalidEntityException("L'inscription n'a pas pu aboutir", ErrorCodes.INSCRIPTION_NOT_VALID);
        }

        String identifiant = propre(saisie.identifiant());
        String courriel = propre(saisie.courriel());
        List<String> erreurs = new ArrayList<>();
        if (propre(saisie.nomCommerce()).isEmpty()) {
            erreurs.add("Le nom du commerce est obligatoire");
        } else if (propre(saisie.nomCommerce()).length() > 100) {
            erreurs.add("Le nom du commerce fait au plus 100 caractères");
        }
        if (propre(saisie.telephone()).replaceAll("\\D", "").length() < 8) {
            erreurs.add("Le téléphone du commerce compte au moins 8 chiffres");
        }
        if (propre(saisie.nomGerant()).isEmpty()) {
            erreurs.add("Le nom du gérant est obligatoire");
        }
        if (!IDENTIFIANT.matcher(identifiant).matches()) {
            erreurs.add("L'identifiant de connexion fait de 3 à 50 caractères : lettres, chiffres, point, tiret");
        }
        if (!COURRIEL.matcher(courriel).matches()) {
            erreurs.add("L'adresse de courriel n'est pas valide");
        }
        if (saisie.motDePasse() == null || saisie.motDePasse().length() < 8) {
            erreurs.add("Le mot de passe fait au moins 8 caractères");
        }
        if (!erreurs.isEmpty()) {
            throw new InvalidEntityException("L'inscription n'est pas complète", ErrorCodes.INSCRIPTION_NOT_VALID, erreurs);
        }
        if (Boolean.TRUE.equals(utilisateurRepository.existsByUsername(identifiant))) {
            throw new InvalidEntityException("Cet identifiant est déjà pris : choisissez-en un autre",
                    ErrorCodes.INSCRIPTION_NOT_VALID);
        }
        if (Boolean.TRUE.equals(utilisateurRepository.existsByEmail(courriel))) {
            throw new InvalidEntityException(
                    "Cette adresse de courriel a déjà un compte. Connectez-vous, ou utilisez une autre adresse",
                    ErrorCodes.INSCRIPTION_NOT_VALID);
        }

        LocalDate aujourdhui = LocalDate.now(horloge);
        Entreprise entreprise = new Entreprise();
        entreprise.setNom(propre(saisie.nomCommerce()));
        entreprise.setTel(propre(saisie.telephone()));
        entreprise.setEmail_Entreprise(courriel);
        entreprise.setTauxTva(com.jumpy.tech.gestionstock.gestiondestock.dto.EntrepriseDto.TAUX_TVA_PAR_DEFAUT);
        if (!propre(saisie.ville()).isEmpty()) {
            Adresse adresse = new Adresse();
            adresse.setVille(propre(saisie.ville()));
            entreprise.setAdresse(adresse);
        }
        entreprise.setActivee(false);
        entreprise.setAbonnementEcheance(aujourdhui.plusMonths(Abonnements.MOIS_OFFERTS));
        entreprise = entrepriseRepository.save(entreprise);
        sites.creerSitePrincipal(entreprise.getId());

        Utilisateur gerant = new Utilisateur(identifiant, courriel, encodeur.encode(saisie.motDePasse()));
        gerant.setNom(propre(saisie.nomGerant()));
        gerant.setPrenoms(propre(saisie.prenomGerant()).isEmpty() ? null : propre(saisie.prenomGerant()));
        gerant.setEntreprise(entreprise);
        gerant.setActif(true);
        // Il a choisi son mot de passe lui-meme : rien a changer a la premiere connexion.
        gerant.setMotdepasseAChanger(false);
        gerant.setRoles(new HashSet<>(Set.of(roleRepository.findByRoleName(ERole.ROLE_ADMIN)
                .orElseThrow(() -> new EntityNotFoundException(
                        "Le rôle ROLE_ADMIN n'existe pas en base", ErrorCodes.ROLES_NOT_FOUND)))));
        utilisateurRepository.save(gerant);

        prevenirLEditeur(entreprise, gerant);
        log.info("Inscription libre : commerce {} ({}) par {}", entreprise.getId(), entreprise.getNom(), identifiant);
        return new InscriptionFaiteDto(entreprise.getId(), entreprise.getNom(), identifiant,
                entreprise.getAbonnementEcheance());
    }

    /** Un mot aux super-administrateurs : un commerce attend d'etre active. */
    private void prevenirLEditeur(Entreprise entreprise, Utilisateur gerant) {
        String corps = """
                Un nouveau commerce s'est inscrit et attend son activation.

                Commerce : %s
                Téléphone : %s
                Ville : %s
                Gérant : %s %s (%s, %s)
                """.formatted(entreprise.getNom(), entreprise.getTel(),
                entreprise.getAdresse() == null ? "—" : entreprise.getAdresse().getVille(),
                gerant.getNom(), gerant.getPrenoms() == null ? "" : gerant.getPrenoms(),
                gerant.getUsername(), gerant.getEmail());
        if (StringUtils.hasText(adressePublique)) {
            corps += "\nPour l'activer : " + adressePublique + "/commerces";
        }
        for (Utilisateur editeur : utilisateurRepository.findDestinatairesActifs(null, List.of(ERole.ROLE_SUPER_ADMIN))) {
            if (StringUtils.hasText(editeur.getEmail())) {
                notifications.mettreEnFile(editeur.getEmail(), "Nouveau commerce à activer — " + entreprise.getNom(),
                        corps, entreprise.getId());
            }
        }
    }

    /** Pas plus de quelques inscriptions par heure depuis la meme adresse. */
    private void limiter(String adresseIp) {
        String cle = adresseIp == null ? "?" : adresseIp;
        Instant maintenant = horloge.instant();
        Deque<Instant> fenetre = recentes.computeIfAbsent(cle, c -> new ArrayDeque<>());
        synchronized (fenetre) {
            while (!fenetre.isEmpty() && fenetre.peekFirst().isBefore(maintenant.minus(FENETRE))) {
                fenetre.pollFirst();
            }
            if (fenetre.size() >= INSCRIPTIONS_PAR_HEURE) {
                throw new AccesRefuseException("Trop d'inscriptions depuis cette connexion. Réessayez dans une heure.",
                        ErrorCodes.INSCRIPTIONS_TROP_NOMBREUSES, List.of(), 429);
            }
            fenetre.addLast(maintenant);
        }
    }

    private static String propre(String valeur) {
        return valeur == null ? "" : valeur.trim();
    }
}
