package com.jumpy.tech.gestionstock.gestiondestock.abonnement;

import com.jumpy.tech.gestionstock.gestiondestock.abonnement.AbonnementDtos.AbonnementDto;
import com.jumpy.tech.gestionstock.gestiondestock.abonnement.AbonnementDtos.NouveauPaiementDto;
import com.jumpy.tech.gestionstock.gestiondestock.abonnement.AbonnementDtos.PaiementDto;
import com.jumpy.tech.gestionstock.gestiondestock.abonnement.AbonnementDtos.ReglagesDto;
import com.jumpy.tech.gestionstock.gestiondestock.abonnement.AbonnementDtos.TarifsDto;
import com.jumpy.tech.gestionstock.gestiondestock.config.security.Cloisonnement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ERole;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Entreprise;
import com.jumpy.tech.gestionstock.gestiondestock.entities.FormuleAbonnement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.MoyenPaiement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.PaiementAbonnement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ReglagesPlateforme;
import com.jumpy.tech.gestionstock.gestiondestock.entities.TypeNotification;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Utilisateur;
import com.jumpy.tech.gestionstock.gestiondestock.exception.EntityNotFoundException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.ErrorCodes;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import com.jumpy.tech.gestionstock.gestiondestock.repository.EntrepriseRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.PaiementAbonnementRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.ReglagesPlateformeRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.UtilisateurRepository;
import com.jumpy.tech.gestionstock.gestiondestock.service.NotificationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * L'abonnement des commerces : ce que le commercant en lit, et ce que l'editeur en fait — activer,
 * enregistrer un paiement, regler les tarifs.
 *
 * Le paiement est saisi par l'editeur, a la reception d'un Mobile Money, d'un virement ou d'especes ;
 * paye avec Xen, il s'enregistre seul. Chaque paiement est conserve avec l'echeance qu'il a
 * trouvee et celle qu'il a laissee.
 */
@Service
@Slf4j
public class Abonnements {

    /** L'annee offerte a l'inscription. */
    public static final int MOIS_OFFERTS = 12;

    static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final EntrepriseRepository entrepriseRepository;
    private final PaiementAbonnementRepository paiementRepository;
    private final ReglagesPlateformeRepository reglagesRepository;
    private final UtilisateurRepository utilisateurRepository;
    private final NotificationService notifications;
    private final Cloisonnement cloisonnement;

    public Abonnements(EntrepriseRepository entrepriseRepository,
                       PaiementAbonnementRepository paiementRepository,
                       ReglagesPlateformeRepository reglagesRepository,
                       UtilisateurRepository utilisateurRepository,
                       NotificationService notifications,
                       Cloisonnement cloisonnement) {
        this.entrepriseRepository = entrepriseRepository;
        this.paiementRepository = paiementRepository;
        this.reglagesRepository = reglagesRepository;
        this.utilisateurRepository = utilisateurRepository;
        this.notifications = notifications;
        this.cloisonnement = cloisonnement;
    }

    // --- ce que lit le commercant -------------------------------------------------------------

    /** L'abonnement du commerce du compte connecte. */
    @Transactional(readOnly = true)
    public AbonnementDto mien() {
        Long id = cloisonnement.entrepriseCourante();
        if (id == null) {
            throw new EntityNotFoundException("Ce compte n'est rattaché à aucun commerce", ErrorCodes.ENTREPRISE_NOT_FOUND);
        }
        return abonnementDe(entreprise(id), LocalDate.now());
    }

    AbonnementDto abonnementDe(Entreprise entreprise, LocalDate aujourdhui) {
        ReglagesPlateforme reglages = reglagesBruts();
        return new AbonnementDto(
                entreprise.statut(aujourdhui),
                entreprise.isActivee(),
                entreprise.getCreationDate(),
                entreprise.getAbonnementEcheance(),
                entreprise.finDeGrace(),
                entreprise.getAbonnementEcheance() == null ? null
                        : (int) ChronoUnit.DAYS.between(aujourdhui, entreprise.getAbonnementEcheance()),
                entreprise.getFormule(),
                reglages.getPrixMensuel(),
                reglages.getPrixAnnuel(),
                reglages.getInstructionsPaiement(),
                paiementRepository.findAllByIdEntrepriseOrderByPayeLeDescIdDesc(entreprise.getId()).stream()
                        .map(PaiementDto::de).toList());
    }

    /** Ce que voit celui qui s'inscrit, avant d'avoir un compte. */
    @Transactional(readOnly = true)
    public TarifsDto tarifs() {
        ReglagesPlateforme reglages = reglagesBruts();
        return new TarifsDto(MOIS_OFFERTS, reglages.getPrixMensuel(), reglages.getPrixAnnuel());
    }

    /**
     * Pourquoi la porte est fermee a ce compte, dit a celui qui vient de donner le bon mot de passe.
     *
     * Ne s'appelle qu'apres verification du mot de passe : dire « votre abonnement a expire » a qui
     * essaie des identifiants au hasard lui apprendrait que le compte existe.
     */
    @Transactional(readOnly = true)
    public List<String> raisonsDeFermeture(Utilisateur compte) {
        List<String> raisons = new ArrayList<>();
        Entreprise entreprise = compte.getEntreprise();
        if (!compte.isActif()) {
            raisons.add("Votre compte a été désactivé. Adressez-vous au gérant de votre commerce.");
            return raisons;
        }
        if (entreprise == null) {
            return raisons;
        }
        if (entreprise.isSuspendue()) {
            raisons.add("L'accès à « " + entreprise.getNom() + " » est suspendu. Contactez l'éditeur pour le rouvrir.");
        } else if (!entreprise.accesOuvert(LocalDate.now())) {
            raisons.add("L'abonnement de « " + entreprise.getNom() + " » a expiré le "
                    + entreprise.getAbonnementEcheance().format(DATE) + ". Réglez-le pour rouvrir l'accès : "
                    + "vos données sont conservées intactes.");
        }
        ReglagesPlateforme reglages = reglagesBruts();
        String tarifs = tarifsEnClair(reglages);
        if (!tarifs.isEmpty()) {
            raisons.add(tarifs);
        }
        if (StringUtils.hasText(reglages.getInstructionsPaiement())) {
            raisons.add(reglages.getInstructionsPaiement());
        }
        return raisons;
    }

    // --- ce que fait l'editeur ----------------------------------------------------------------

    /** Ouvre a la vente un commerce inscrit par lui-meme, et le fait savoir a son gerant. */
    @Transactional
    public void activer(Long idEntreprise) {
        exigerLEditeur();
        Entreprise entreprise = entreprise(idEntreprise);
        if (entreprise.isActivee()) {
            return;
        }
        entreprise.setActivee(true);
        entreprise.setActiveeLe(Instant.now());
        entrepriseRepository.save(entreprise);
        log.info("Commerce {} activé", entreprise.getNom());

        String echeance = entreprise.getAbonnementEcheance() == null ? ""
                : " Votre abonnement est offert jusqu'au " + entreprise.getAbonnementEcheance().format(DATE) + ".";
        prevenirLesGerants(entreprise, "Votre commerce est activé",
                "« " + entreprise.getNom() + " » est ouvert : vous pouvez vendre, acheter et faire bouger votre stock."
                        + echeance,
                "activation");
    }

    /**
     * Un paiement recu : l'echeance est reportee d'un mois ou d'un an.
     *
     * Elle repart de l'echeance en cours tant que la porte est ouverte — un paiement en avance, ou
     * en retard dans les jours de grace, ne fait ni perdre ni gagner de jours. Une fois la porte
     * fermee, elle repart du jour du paiement : on ne fait pas payer les semaines ou le commerce
     * n'a pas pu entrer.
     */
    @Transactional
    public PaiementDto enregistrerPaiement(Long idEntreprise, NouveauPaiementDto saisie) {
        exigerLEditeur();
        Entreprise entreprise = entreprise(idEntreprise);
        LocalDate aujourdhui = LocalDate.now();
        List<String> erreurs = new ArrayList<>();
        if (saisie == null || saisie.formule() == null) {
            erreurs.add("Choisissez la formule payée : mensuelle ou annuelle");
        }
        if (saisie == null || saisie.montant() == null || saisie.montant().signum() < 0) {
            erreurs.add("Le montant reçu est obligatoire, et positif");
        }
        LocalDate payeLe = saisie == null || saisie.payeLe() == null ? aujourdhui : saisie.payeLe();
        if (payeLe.isAfter(aujourdhui)) {
            erreurs.add("Un paiement ne peut pas être daté de demain");
        }
        if (saisie != null && saisie.reference() != null && saisie.reference().length() > 100) {
            erreurs.add("La référence fait au plus 100 caractères");
        }
        if (!erreurs.isEmpty()) {
            throw new InvalidEntityException("Le paiement n'est pas valide", ErrorCodes.ABONNEMENT_NOT_VALID, erreurs);
        }

        var auteur = SecurityContextHolder.getContext().getAuthentication();
        return PaiementDto.de(prolonger(entreprise, saisie, payeLe, auteur == null ? null : auteur.getName()));
    }

    /**
     * Un abonnement paye avec Xen : l'argent est deja sur le compte de l'editeur, il n'a rien a
     * saisir. Rend l'identifiant du paiement. N'est appele que par {@code PaiementsXen}, une fois
     * l'encaissement confirme.
     */
    @Transactional
    public Long enregistrerPaiementXen(Long idEntreprise, FormuleAbonnement formule, BigDecimal montant,
                                       String reference, String par) {
        return prolonger(entreprise(idEntreprise),
                new NouveauPaiementDto(formule, montant, MoyenPaiement.XEN, reference, null), LocalDate.now(), par)
                .getId();
    }

    private PaiementAbonnement prolonger(Entreprise entreprise, NouveauPaiementDto saisie, LocalDate payeLe, String par) {
        LocalDate aujourdhui = LocalDate.now();
        LocalDate avant = entreprise.getAbonnementEcheance();
        LocalDate depart = avant != null && entreprise.accesOuvert(aujourdhui) ? avant : aujourdhui;
        LocalDate apres = saisie.formule().prolonger(depart);

        PaiementAbonnement paiement = new PaiementAbonnement();
        paiement.setIdEntreprise(entreprise.getId());
        paiement.setFormule(saisie.formule());
        paiement.setMontant(saisie.montant());
        paiement.setMoyen(saisie.moyen() == null ? MoyenPaiement.AUTRE : saisie.moyen());
        paiement.setReference(StringUtils.hasText(saisie.reference()) ? saisie.reference().trim() : null);
        paiement.setPayeLe(payeLe);
        paiement.setEcheanceAvant(avant);
        paiement.setEcheanceApres(apres);
        paiement.setEnregistrePar(par);
        PaiementAbonnement enregistre = paiementRepository.save(paiement);

        entreprise.setAbonnementEcheance(apres);
        entreprise.setFormule(saisie.formule());
        // Une echeance neuve : les rappels repartent de zero.
        entreprise.setRappelEnvoye(null);
        entrepriseRepository.save(entreprise);
        log.info("Paiement {} de {} recu pour {} : échéance {} -> {}", saisie.formule(), saisie.montant(),
                entreprise.getNom(), avant, apres);

        prevenirLesGerants(entreprise, "Paiement reçu, merci",
                "Votre paiement de " + montant(saisie.montant()) + " est enregistré. Votre abonnement court "
                        + "désormais jusqu'au " + apres.format(DATE) + ".",
                "paiement:" + enregistre.getId());
        return enregistre;
    }

    @Transactional(readOnly = true)
    public List<PaiementDto> paiements(Long idEntreprise) {
        exigerLEditeur();
        entreprise(idEntreprise);
        return paiementRepository.findAllByIdEntrepriseOrderByPayeLeDescIdDesc(idEntreprise).stream()
                .map(PaiementDto::de).toList();
    }

    @Transactional(readOnly = true)
    public ReglagesDto reglages() {
        exigerLEditeur();
        ReglagesPlateforme r = reglagesBruts();
        return new ReglagesDto(r.getPrixMensuel(), r.getPrixAnnuel(), r.getInstructionsPaiement());
    }

    @Transactional
    public ReglagesDto modifierReglages(ReglagesDto saisie) {
        exigerLEditeur();
        List<String> erreurs = new ArrayList<>();
        if (saisie == null) {
            throw new InvalidEntityException("Aucun réglage reçu", ErrorCodes.ABONNEMENT_NOT_VALID);
        }
        if (saisie.prixMensuel() != null && saisie.prixMensuel().signum() < 0) {
            erreurs.add("Le prix mensuel ne peut pas être négatif");
        }
        if (saisie.prixAnnuel() != null && saisie.prixAnnuel().signum() < 0) {
            erreurs.add("Le prix annuel ne peut pas être négatif");
        }
        if (saisie.instructionsPaiement() != null && saisie.instructionsPaiement().length() > 2000) {
            erreurs.add("Les instructions de paiement font au plus 2000 caractères");
        }
        if (!erreurs.isEmpty()) {
            throw new InvalidEntityException("Les réglages ne sont pas valides", ErrorCodes.ABONNEMENT_NOT_VALID, erreurs);
        }
        ReglagesPlateforme r = reglagesBruts();
        r.setPrixMensuel(saisie.prixMensuel());
        r.setPrixAnnuel(saisie.prixAnnuel());
        r.setInstructionsPaiement(StringUtils.hasText(saisie.instructionsPaiement())
                ? saisie.instructionsPaiement().trim() : null);
        reglagesRepository.save(r);
        return reglages();
    }

    // --- outils -------------------------------------------------------------------------------

    /**
     * Un mot aux administrateurs du commerce : dans l'application, et par courriel — le second
     * compte quand la porte est fermee et que l'application ne s'ouvre plus.
     */
    void prevenirLesGerants(Entreprise entreprise, String titre, String corps, String cle) {
        notifications.prevenirLesRoles(entreprise.getId(), List.of(ERole.ROLE_ADMIN), TypeNotification.ABONNEMENT,
                titre, corps, "/abonnement", "abonnement:" + cle);
        String instructions = reglagesBruts().getInstructionsPaiement();
        for (Utilisateur gerant : utilisateurRepository.findDestinatairesActifs(entreprise.getId(), List.of(ERole.ROLE_ADMIN))) {
            if (StringUtils.hasText(gerant.getEmail())) {
                String courriel = "Bonjour,\n\n" + corps + "\n";
                if (StringUtils.hasText(instructions) && !cle.startsWith("paiement") && !cle.equals("activation")) {
                    courriel += "\nPour régler votre abonnement :\n" + instructions + "\n";
                }
                notifications.mettreEnFile(gerant.getEmail(), titre + " — " + entreprise.getNom(), courriel,
                        entreprise.getId());
            }
        }
    }

    String tarifsEnClair(ReglagesPlateforme reglages) {
        List<String> prix = new ArrayList<>();
        if (reglages.getPrixMensuel() != null) {
            prix.add(montant(reglages.getPrixMensuel()) + " par mois");
        }
        if (reglages.getPrixAnnuel() != null) {
            prix.add(montant(reglages.getPrixAnnuel()) + " par an");
        }
        return prix.isEmpty() ? "" : "Tarifs : " + String.join(", ou ", prix) + ".";
    }

    static String montant(BigDecimal valeur) {
        java.text.DecimalFormat format = new java.text.DecimalFormat("#,##0.##",
                java.text.DecimalFormatSymbols.getInstance(java.util.Locale.FRANCE));
        return format.format(valeur) + " F CFA";
    }

    ReglagesPlateforme reglagesBruts() {
        return reglagesRepository.findById(ReglagesPlateforme.UNIQUE).orElseGet(ReglagesPlateforme::new);
    }

    private Entreprise entreprise(Long id) {
        if (id == null) {
            throw new EntityNotFoundException("Aucun commerce n'est désigné", ErrorCodes.ENTREPRISE_NOT_FOUND);
        }
        return entrepriseRepository.findById(id).orElseThrow(() -> new EntityNotFoundException(
                "Aucun commerce avec l'identifiant " + id, ErrorCodes.ENTREPRISE_NOT_FOUND));
    }

    private void exigerLEditeur() {
        if (!cloisonnement.estSuperAdmin()) {
            throw new AccessDeniedException("Seul l'éditeur gère les abonnements");
        }
    }
}
