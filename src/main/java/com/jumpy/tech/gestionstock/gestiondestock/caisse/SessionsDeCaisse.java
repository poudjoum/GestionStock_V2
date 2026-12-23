package com.jumpy.tech.gestionstock.gestiondestock.caisse;

import com.jumpy.tech.gestionstock.gestiondestock.repository.ReglementFournisseurRepository;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.TiroirOuvertDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.ClotureDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.EncaissementDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.LigneBilletageDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.MouvementDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.OuvertureDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.RapportDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.ReglagesDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.SessionDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.TiroirDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.TotalParModeDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.ValidationDto;
import com.jumpy.tech.gestionstock.gestiondestock.config.security.Cloisonnement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ERole;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Entreprise;
import com.jumpy.tech.gestionstock.gestiondestock.entities.LigneBilletage;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.MomentBilletage;
import com.jumpy.tech.gestionstock.gestiondestock.entities.MouvementCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Reglement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.SessionCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Site;
import com.jumpy.tech.gestionstock.gestiondestock.entities.StatutSessionCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.entities.TypeMouvementCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.entities.TypeNotification;
import com.jumpy.tech.gestionstock.gestiondestock.exception.AccesRefuseException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.EntityNotFoundException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.ErrorCodes;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import com.jumpy.tech.gestionstock.gestiondestock.repository.EntrepriseRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.LigneBilletageRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.MouvementCaisseRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.ReglementRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.SessionCaisseRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.UtilisateurRepository;
import com.jumpy.tech.gestionstock.gestiondestock.service.NotificationService;
import com.jumpy.tech.gestionstock.gestiondestock.site.SiteCourant;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Les tiroirs de caisse, de l'ouverture a la validation du gerant.
 *
 * Le cycle : le caissier ouvre avec un fond compte billet par billet ; il encaisse, sort de
 * l'argent pour une depense justifiee, verse a la banque ou au coffre ; il cloture en comptant son
 * tiroir sans savoir ce qu'il devrait y trouver ; le gerant recompte ce qu'on lui remet et valide.
 * L'ecart officiel est le sien : l'argent recu, moins ce que le systeme attendait.
 */
@Service
@Slf4j
public class SessionsDeCaisse {

    /** Les moyens de paiement qui sont dans le tiroir, et que l'on compte. */
    private static final Set<ModeReglement> DANS_LE_TIROIR = Set.of(ModeReglement.ESPECES, ModeReglement.CHEQUE);

    private final SessionCaisseRepository sessionRepository;
    private final LigneBilletageRepository billetageRepository;
    private final MouvementCaisseRepository mouvementRepository;
    private final ReglementRepository reglementRepository;
    private final EntrepriseRepository entrepriseRepository;
    private final UtilisateurRepository utilisateurRepository;
    private final Cloisonnement cloisonnement;
    private final SiteCourant siteCourant;
    private final NotificationService notifications;
    private final ReglementFournisseurRepository paiementsFournisseurs;

    public SessionsDeCaisse(SessionCaisseRepository sessionRepository,
                            LigneBilletageRepository billetageRepository,
                            MouvementCaisseRepository mouvementRepository,
                            ReglementRepository reglementRepository,
                            EntrepriseRepository entrepriseRepository,
                            UtilisateurRepository utilisateurRepository,
                            Cloisonnement cloisonnement,
                            SiteCourant siteCourant,
                            NotificationService notifications,
                            ReglementFournisseurRepository paiementsFournisseurs) {
        this.sessionRepository = sessionRepository;
        this.billetageRepository = billetageRepository;
        this.mouvementRepository = mouvementRepository;
        this.reglementRepository = reglementRepository;
        this.entrepriseRepository = entrepriseRepository;
        this.utilisateurRepository = utilisateurRepository;
        this.cloisonnement = cloisonnement;
        this.siteCourant = siteCourant;
        this.notifications = notifications;
        this.paiementsFournisseurs = paiementsFournisseurs;
    }

    // --- L'ouverture -------------------------------------------------------------------------

    /**
     * Le caissier connecte ouvre son tiroir, dans le magasin ou il travaille.
     *
     * Un seul tiroir ouvert a la fois par caissier : sans cela, un encaissement ne saurait pas
     * dans lequel tomber.
     */
    @Transactional
    public SessionDto ouvrir(OuvertureDto demande) {
        Long caissier = cloisonnement.utilisateurCourant();
        Long entreprise = cloisonnement.entrepriseCourante();
        Site site = siteCourant.site();
        if (caissier == null || entreprise == null || site == null) {
            throw new InvalidEntityException("Seul un employé d'un commerce ouvre une caisse",
                    ErrorCodes.SESSION_CAISSE_NOT_VALID);
        }
        if (sessionRepository.findByIdCaissierAndStatut(caissier, StatutSessionCaisse.OUVERTE).isPresent()) {
            throw dejaOuverte();
        }

        List<LigneBilletageDto> billetage = billetageValide(demande == null ? null : demande.getBilletage());
        BigDecimal fond = montantCompte(demande == null ? null : demande.getFond(), billetage, "Le fond de caisse");

        SessionCaisse session = new SessionCaisse();
        session.setIdEntreprise(entreprise);
        session.setSite(site);
        session.setIdCaissier(caissier);
        session.setStatut(StatutSessionCaisse.OUVERTE);
        session.setOuverteLe(Instant.now());
        session.setFondOuverture(fond);
        try {
            // Flush immediat : deux ouvertures simultanees passent toutes deux la verification
            // ci-dessus, et c'est l'index unique qui tranche. Mieux vaut l'apprendre ici, avec un
            // message clair, qu'a la fin de la transaction.
            session = sessionRepository.saveAndFlush(session);
        } catch (DataIntegrityViolationException collision) {
            throw dejaOuverte();
        }

        List<LigneBilletage> lignes = enregistrerBilletage(session, MomentBilletage.OUVERTURE, billetage);
        log.info("Caisse ouverte : session {} du caissier {} au site {}, fond {}",
                session.getId(), caissier, site.getId(), fond);
        return enDto(session, lignes);
    }

    /** Le tiroir ouvert du caissier connecte, s'il en a un. */
    public Optional<SessionDto> maSessionOuverte() {
        return maSession().map(s -> enDto(s, billetage(s, MomentBilletage.OUVERTURE)));
    }

    /**
     * Les ventes encaissees dans le tiroir ouvert du caissier connecte, une par une et sans total :
     * de quoi retrouver un ticket, pas de quoi connaitre ce que le tiroir doit contenir.
     */
    @Transactional(readOnly = true)
    public List<EncaissementDto> mesEncaissements() {
        return maSession()
                .map(s -> reglementRepository.findAllBySessionIdOrderByDateReglementDesc(s.getId()).stream()
                        .map(EncaissementDto::fromEntity)
                        .toList())
                .orElse(List.of());
    }

    // --- Les sorties et les versements -------------------------------------------------------

    /**
     * Une depense payee depuis le tiroir, ou de l'argent mis a l'abri.
     *
     * On ne sort pas plus que le tiroir ne contient : un versement de cent mille francs dans un
     * tiroir qui en attend quatre-vingt est une erreur de saisie, et l'accepter ferait apparaitre
     * un excedent fantome a la cloture.
     */
    @Transactional
    public MouvementDto enregistrerMouvement(MouvementDto demande) {
        SessionCaisse session = maSession().orElseThrow(this::pasDeCaisseOuverte);
        List<String> erreurs = new ArrayList<>();
        if (demande == null) {
            throw new InvalidEntityException("Le mouvement est vide", ErrorCodes.SESSION_CAISSE_NOT_VALID);
        }
        if (demande.getType() == null) {
            erreurs.add("Dites s'il s'agit d'une sortie ou d'un versement");
        }
        if (demande.getMode() == null || !DANS_LE_TIROIR.contains(demande.getMode())) {
            erreurs.add("Seuls des espèces ou des chèques sortent du tiroir");
        }
        if (demande.getMontant() == null || demande.getMontant().signum() <= 0) {
            erreurs.add("Le montant doit être strictement positif");
        }
        if (!StringUtils.hasText(demande.getMotif())) {
            erreurs.add("Le motif est obligatoire : c'est lui qui justifie la sortie");
        }
        if (demande.getType() == TypeMouvementCaisse.VERSEMENT && demande.getDestination() == null) {
            erreurs.add("Un versement dit où part l'argent : banque, coffre, gérant ou autre");
        }
        Integer nombreCheques = null;
        if (demande.getMode() == ModeReglement.CHEQUE) {
            nombreCheques = demande.getNombreCheques() == null ? 1 : demande.getNombreCheques();
            if (nombreCheques < 1) {
                erreurs.add("Un mouvement de chèques en porte au moins un");
            }
        }
        if (!erreurs.isEmpty()) {
            throw new InvalidEntityException("Le mouvement de caisse est invalide",
                    ErrorCodes.SESSION_CAISSE_NOT_VALID, erreurs);
        }

        Contenu contenu = contenu(session);
        BigDecimal disponible = demande.getMode() == ModeReglement.ESPECES
                ? contenu.especesAttendues() : contenu.chequesAttendus();
        // Le refus ne dit pas ce que le tiroir contient : celui qui sort l'argent est le caissier
        // de ce tiroir, et lui donner le disponible, c'etait lui donner l'attendu avant sa
        // cloture a l'aveugle.
        if (demande.getMontant().compareTo(disponible) > 0) {
            throw new InvalidEntityException("Le tiroir ne contient pas autant",
                    ErrorCodes.SESSION_CAISSE_NOT_VALID,
                    List.of("Recomptez le tiroir avant de sortir cette somme"));
        }
        if (nombreCheques != null && nombreCheques > contenu.nombreChequesAttendus()) {
            throw new InvalidEntityException("Le tiroir ne contient pas autant de chèques",
                    ErrorCodes.SESSION_CAISSE_NOT_VALID,
                    List.of("Recomptez les chèques avant de les sortir"));
        }

        MouvementCaisse mouvement = new MouvementCaisse();
        mouvement.setSession(session);
        mouvement.setIdEntreprise(session.getIdEntreprise());
        mouvement.setType(demande.getType());
        mouvement.setMode(demande.getMode());
        mouvement.setMontant(demande.getMontant());
        mouvement.setNombreCheques(nombreCheques);
        mouvement.setDateMouvement(Instant.now());
        mouvement.setMotif(demande.getMotif().trim());
        mouvement.setCategorie(texte(demande.getCategorie()));
        // Une sortie n'a pas de destination : l'argent paie quelqu'un, il n'est pas mis a l'abri.
        mouvement.setDestination(demande.getType() == TypeMouvementCaisse.VERSEMENT ? demande.getDestination() : null);
        mouvement.setBeneficiaire(texte(demande.getBeneficiaire()));
        mouvement.setReference(texte(demande.getReference()));
        mouvement.setIdAuteur(cloisonnement.utilisateurCourant());
        mouvement = mouvementRepository.save(mouvement);
        log.info("Caisse {} : {} de {} en {} ({})", session.getId(), mouvement.getType(),
                mouvement.getMontant(), mouvement.getMode(), mouvement.getMotif());
        return MouvementDto.fromEntity(mouvement);
    }

    /** Se reprendre sur un mouvement saisi par erreur, tant que le tiroir est ouvert. */
    @Transactional
    public void supprimerMouvement(Long idMouvement) {
        SessionCaisse session = maSession().orElseThrow(this::pasDeCaisseOuverte);
        MouvementCaisse mouvement = mouvementRepository.findById(idMouvement)
                .filter(m -> m.getSession().getId().equals(session.getId()))
                .orElseThrow(() -> new EntityNotFoundException(
                        "Aucun mouvement " + idMouvement + " dans votre caisse ouverte",
                        ErrorCodes.SESSION_CAISSE_NOT_FOUND));
        if (paiementsFournisseurs.existsByIdMouvementCaisse(idMouvement)) {
            throw new InvalidEntityException("Cette sortie paie une facture fournisseur",
                    ErrorCodes.SESSION_CAISSE_NOT_VALID,
                    List.of("L'administrateur ou le comptable retire ce paiement depuis la facture"));
        }
        mouvementRepository.delete(mouvement);
        log.info("Caisse {} : mouvement {} repris", session.getId(), idMouvement);
    }

    // --- Un fournisseur paye au tiroir ---------------------------------------------------------

    /** Les tiroirs ouverts du commerce : ceux ou l'on peut prendre de quoi payer un fournisseur. */
    @Transactional(readOnly = true)
    public List<TiroirOuvertDto> tiroirsOuverts() {
        return sessionRepository.rechercher(cloisonnement.entrepriseCourante(), StatutSessionCaisse.OUVERTE, null, null,
                        Pageable.unpaged()).stream()
                .map(s -> new TiroirOuvertDto(s.getId(), nomDe(s.getIdCaissier()), s.getSite().getNom(), s.getOuverteLe())).toList();
    }

    /**
     * L'argent d'une facture fournisseur, pris dans un tiroir ouvert : sans cette sortie, le caissier
     * porterait le manque le soir. La categorie commence par « Achat » pour que le bilan ne compte pas
     * deux fois ce que la facture lui dit deja.
     */
    @Transactional
    public Long sortirPourFournisseur(Long idSession, BigDecimal montant, String motif, String beneficiaire, String reference) {
        SessionCaisse session = sessionRepository.findById(idSession)
                .filter(s -> Objects.equals(s.getIdEntreprise(), cloisonnement.entrepriseCourante()))
                .orElseThrow(() -> new EntityNotFoundException("Aucune caisse avec l'identifiant " + idSession,
                        ErrorCodes.SESSION_CAISSE_NOT_FOUND));
        if (session.getStatut() != StatutSessionCaisse.OUVERTE) {
            throw new InvalidEntityException("Cette caisse n'est plus ouverte", ErrorCodes.SESSION_CAISSE_NOT_VALID);
        }
        if (montant.compareTo(contenu(session).especesAttendues()) > 0) {
            throw new InvalidEntityException("Ce tiroir ne contient pas autant", ErrorCodes.SESSION_CAISSE_NOT_VALID);
        }
        MouvementCaisse m = new MouvementCaisse();
        m.setSession(session);
        m.setIdEntreprise(session.getIdEntreprise());
        m.setType(TypeMouvementCaisse.SORTIE);
        m.setMode(ModeReglement.ESPECES);
        m.setMontant(montant);
        m.setDateMouvement(Instant.now());
        m.setMotif(motif);
        m.setCategorie("Achat : facture fournisseur");
        m.setBeneficiaire(beneficiaire);
        m.setReference(reference);
        m.setIdAuteur(cloisonnement.utilisateurCourant());
        return mouvementRepository.save(m).getId();
    }

    /** Le paiement est retire : l'argent revient au tiroir, s'il est encore ouvert. */
    @Transactional
    public void rendreDuFournisseur(Long idMouvement) {
        MouvementCaisse m = mouvementRepository.findById(idMouvement).orElseThrow();
        if (m.getSession().getStatut() != StatutSessionCaisse.OUVERTE) {
            throw new InvalidEntityException("L'argent a été pris dans une caisse déjà clôturée : ce paiement ne se retire plus",
                    ErrorCodes.SESSION_CAISSE_NOT_VALID);
        }
        mouvementRepository.delete(m);
    }

    // --- La cloture ---------------------------------------------------------------------------

    /**
     * Le caissier compte son tiroir et le ferme.
     *
     * Il declare ce qu'il trouve sans avoir vu ce qu'il devrait trouver : c'est ce qui donne un
     * sens a l'ecart. Le rapport complet lui est rendu ensuite.
     */
    @Transactional
    public RapportDto cloturer(ClotureDto demande) {
        return clore(maSession().orElseThrow(this::pasDeCaisseOuverte), demande, null);
    }

    /**
     * Le gerant ferme le tiroir d'un caissier parti sans le faire.
     *
     * Le tiroir resterait sinon ouvert pour toujours : son caissier ne pourrait plus en ouvrir
     * un autre, et l'argent de la journee n'aurait pas de rapport. Le gerant compte a sa place, et
     * le commentaire le dit.
     */
    @Transactional
    public RapportDto cloturerALaPlace(Long idSession, ClotureDto demande) {
        if (!cloisonnement.aLeRole(ERole.ROLE_ADMIN) && !cloisonnement.aLeRole(ERole.ROLE_MANAGER)) {
            throw new AccesRefuseException("Seul un gérant ou l'administrateur clôture la caisse d'un autre",
                    ErrorCodes.SESSION_CAISSE_NOT_VALID);
        }
        SessionCaisse session = session(idSession);
        if (session.getStatut() != StatutSessionCaisse.OUVERTE) {
            throw new InvalidEntityException("Cette caisse est déjà clôturée", ErrorCodes.SESSION_CAISSE_NOT_VALID);
        }
        Long gerant = cloisonnement.utilisateurCourant();
        String mention = Objects.equals(gerant, session.getIdCaissier()) ? null
                : "Clôturée par " + nomDe(gerant) + " en l'absence du caissier.";
        return clore(session, demande, mention);
    }

    private RapportDto clore(SessionCaisse session, ClotureDto demande, String mention) {
        List<LigneBilletageDto> billetage = billetageValide(demande == null ? null : demande.getBilletage());
        BigDecimal especes = montantCompte(demande == null ? null : demande.getEspeces(), billetage,
                "Les espèces comptées");
        Cheques cheques = cheques(demande == null ? null : demande.getChequesNombre(),
                demande == null ? null : demande.getChequesMontant());

        session.setStatut(StatutSessionCaisse.CLOTUREE);
        session.setClotureeLe(Instant.now());
        session.setEspecesDeclarees(especes);
        session.setChequesDeclaresNombre(cheques.nombre());
        session.setChequesDeclaresMontant(cheques.montant());
        String commentaire = texte(demande == null ? null : demande.getCommentaire());
        session.setCommentaireCloture(mention == null ? commentaire
                : commentaire == null ? mention : mention + " " + commentaire);
        session = sessionRepository.save(session);
        enregistrerBilletage(session, MomentBilletage.CLOTURE, billetage);

        notifications.prevenirLesRoles(session.getIdEntreprise(), List.of(ERole.ROLE_ADMIN, ERole.ROLE_MANAGER),
                TypeNotification.CAISSE_A_VALIDER, "Caisse à valider",
                nomDe(session.getIdCaissier()) + " a clôturé sa caisse (" + session.getSite().getNom()
                        + ") : " + formate(especes) + " en espèces déclarées.",
                lien(session), "caisse-a-valider:" + session.getId());
        log.info("Caisse {} cloturee : {} en especes, {} cheque(s) pour {}",
                session.getId(), especes, cheques.nombre(), cheques.montant());
        return rapport(session);
    }

    // --- La validation du gerant --------------------------------------------------------------

    /**
     * Le gerant recompte ce qu'on lui remet, et valide.
     *
     * Ce que le systeme attendait est fige a cet instant : une vente hors ligne qui arriverait
     * ensuite ne reecrit pas un rapport signe, elle est montree a part.
     */
    @Transactional
    public RapportDto valider(Long idSession, ValidationDto demande) {
        if (!cloisonnement.aLeRole(ERole.ROLE_ADMIN) && !cloisonnement.aLeRole(ERole.ROLE_MANAGER)) {
            throw new AccesRefuseException("Seul un gérant ou l'administrateur valide une caisse",
                    ErrorCodes.SESSION_CAISSE_NOT_VALID);
        }
        SessionCaisse session = session(idSession);
        if (session.getStatut() != StatutSessionCaisse.CLOTUREE) {
            throw new InvalidEntityException(session.getStatut() == StatutSessionCaisse.OUVERTE
                    ? "Cette caisse est encore ouverte : le caissier doit la clôturer"
                    : "Cette caisse est déjà validée", ErrorCodes.SESSION_CAISSE_NOT_VALID);
        }
        Long validateur = cloisonnement.utilisateurCourant();
        if (Objects.equals(validateur, session.getIdCaissier())) {
            throw new InvalidEntityException("Personne ne valide sa propre caisse",
                    ErrorCodes.SESSION_CAISSE_NOT_VALID,
                    List.of("Un autre gérant ou l'administrateur doit la valider"));
        }

        List<LigneBilletageDto> billetage = billetageValide(demande == null ? null : demande.getBilletage());
        BigDecimal especesRecues = montantCompte(demande == null ? null : demande.getEspeces(), billetage,
                "Les espèces reçues");
        Cheques chequesRecus = cheques(demande == null ? null : demande.getChequesNombre(),
                demande == null ? null : demande.getChequesMontant());

        Contenu contenu = contenu(session);
        BigDecimal ecartEspeces = especesRecues.subtract(contenu.especesAttendues());
        BigDecimal ecartCheques = chequesRecus.montant().subtract(contenu.chequesAttendus());
        boolean ecart = ecartEspeces.signum() != 0 || ecartCheques.signum() != 0
                || chequesRecus.nombre() != contenu.nombreChequesAttendus();
        String observation = texte(demande == null ? null : demande.getObservation());
        if (ecart && observation == null) {
            throw new InvalidEntityException("Un écart se justifie",
                    ErrorCodes.SESSION_CAISSE_NOT_VALID,
                    List.of("Écart en espèces : " + formate(ecartEspeces)
                            + ", en chèques : " + formate(ecartCheques)
                            + " — expliquez-le dans l'observation"));
        }

        session.setEspecesAttendues(contenu.especesAttendues());
        session.setChequesAttendusMontant(contenu.chequesAttendus());
        session.setChequesAttendusNombre(contenu.nombreChequesAttendus());
        session.setEspecesRecues(especesRecues);
        session.setChequesRecusNombre(chequesRecus.nombre());
        session.setChequesRecusMontant(chequesRecus.montant());
        session.setEcartEspeces(ecartEspeces);
        session.setEcartCheques(ecartCheques);
        session.setObservationValidation(observation);
        session.setIdValidateur(validateur);
        session.setValideeLe(Instant.now());
        session.setStatut(StatutSessionCaisse.VALIDEE);
        session = sessionRepository.save(session);
        enregistrerBilletage(session, MomentBilletage.RECEPTION, billetage);

        BigDecimal ampleur = ecartEspeces.abs().add(ecartCheques.abs());
        if (ampleur.compareTo(seuil(session.getIdEntreprise())) > 0) {
            notifications.prevenirLesRoles(session.getIdEntreprise(), List.of(ERole.ROLE_ADMIN),
                    TypeNotification.ECART_CAISSE, "Écart de caisse",
                    "Caisse de " + nomDe(session.getIdCaissier()) + " (" + session.getSite().getNom()
                            + ") : écart de " + formate(ecartEspeces) + " en espèces"
                            + (ecartCheques.signum() != 0 ? " et " + formate(ecartCheques) + " en chèques" : "")
                            + ". " + observation,
                    lien(session), "ecart-caisse:" + session.getId());
        }
        log.info("Caisse {} validee par {} : ecart especes {}, cheques {}",
                session.getId(), validateur, ecartEspeces, ecartCheques);
        return rapport(session);
    }

    // --- Les lectures -------------------------------------------------------------------------

    /** Le rapport d'un tiroir. Un caissier ne lit que les siens. */
    public RapportDto rapport(Long idSession) {
        return rapport(session(idSession));
    }

    /**
     * Les tiroirs de l'entreprise, chaque filtre facultatif. Le caissier ne voit que les siens,
     * quoi qu'il demande.
     */
    public Page<SessionDto> rechercher(StatutSessionCaisse statut, Long idSite, Long idCaissier, Pageable pageable) {
        Long entreprise = cloisonnement.entrepriseCourante();
        if (entreprise == null) {
            return Page.empty(pageable);
        }
        Long caissier = siteCourant.voitTousLesSites() ? idCaissier : cloisonnement.utilisateurCourant();
        Long site = idSite == null ? null : siteCourant.accessible(idSite).getId();
        return sessionRepository.rechercher(entreprise, statut, site, caissier, pageable)
                .map(s -> enDto(s, List.of()));
    }

    // --- Les reglages ---------------------------------------------------------------------------

    public ReglagesDto reglages() {
        Entreprise entreprise = entreprise();
        return new ReglagesDto(entreprise.isCaisseObligatoire(), entreprise.getSeuilEcartCaisse());
    }

    @Transactional
    public ReglagesDto modifierReglages(ReglagesDto demande) {
        if (!cloisonnement.aLeRole(ERole.ROLE_ADMIN)) {
            throw new AccesRefuseException("Seul l'administrateur règle la caisse",
                    ErrorCodes.SESSION_CAISSE_NOT_VALID);
        }
        Entreprise entreprise = entreprise();
        if (demande != null && demande.getCaisseObligatoire() != null) {
            entreprise.setCaisseObligatoire(demande.getCaisseObligatoire());
        }
        if (demande != null && demande.getSeuilEcart() != null) {
            if (demande.getSeuilEcart().signum() < 0) {
                throw new InvalidEntityException("Le seuil d'écart est positif ou nul",
                        ErrorCodes.SESSION_CAISSE_NOT_VALID);
            }
            entreprise.setSeuilEcartCaisse(demande.getSeuilEcart());
        }
        entreprise = entrepriseRepository.save(entreprise);
        return new ReglagesDto(entreprise.isCaisseObligatoire(), entreprise.getSeuilEcartCaisse());
    }

    // --- Ce que les ventes et les encaissements demandent -------------------------------------

    /**
     * Refuse une vente au comptoir sans tiroir ouvert dans ce magasin, quand le commerce l'exige.
     *
     * Les ventes synchronisees n'y passent pas : elles ont deja eu lieu, sur un poste hors ligne,
     * et les refuser les bloquerait pour toujours dans la file du poste.
     */
    public void exigerTiroirOuvert(Site magasin) {
        if (!caisseObligatoire(cloisonnement.entrepriseCourante())) {
            return;
        }
        Long caissier = cloisonnement.utilisateurCourant();
        if (pourEncaissementImmediat(caissier, magasin == null ? null : magasin.getId()) == null) {
            throw new InvalidEntityException("Ouvrez votre caisse avant de vendre",
                    ErrorCodes.SESSION_CAISSE_NOT_VALID,
                    List.of("Le commerce exige une caisse ouverte pour vendre au comptoir"));
        }
    }

    /**
     * Refuse un encaissement d'especes ou de cheque hors de tout tiroir, quand le commerce
     * l'exige. Le mobile money et le virement ne passent pas par un tiroir : le bureau les
     * enregistre sans caisse ouverte.
     */
    public void verifierEncaissement(Long idEntreprise, ModeReglement mode, SessionCaisse session) {
        if (session == null && DANS_LE_TIROIR.contains(mode) && caisseObligatoire(idEntreprise)) {
            throw new InvalidEntityException("Ouvrez votre caisse avant d'encaisser",
                    ErrorCodes.SESSION_CAISSE_NOT_VALID,
                    List.of("Des espèces ou un chèque entrent dans un tiroir : il doit être ouvert"));
        }
    }

    /**
     * Previent quand un encaissement arrive dans un tiroir deja valide — une vente hors ligne
     * synchronisee tard. Le rapport signe ne bouge pas ; le gerant doit savoir que l'argent existe.
     */
    public void signalerSiTardif(Reglement reglement) {
        SessionCaisse session = reglement.getSession();
        if (session == null || session.getStatut() != StatutSessionCaisse.VALIDEE
                || reglement.getMode() == ModeReglement.BON_ACHAT) {
            return;
        }
        notifications.prevenirLesRoles(session.getIdEntreprise(), List.of(ERole.ROLE_ADMIN, ERole.ROLE_MANAGER),
                TypeNotification.ECART_CAISSE, "Encaissement après validation",
                formate(reglement.getMontant()) + " en " + libelle(reglement.getMode())
                        + " sont arrivés dans la caisse de " + nomDe(session.getIdCaissier())
                        + ", déjà validée : une vente faite hors ligne.",
                lien(session), "caisse-tardif:" + session.getId());
    }

    /**
     * Le tiroir dans lequel tombe un encaissement recu maintenant, ou nul.
     *
     * Il doit etre ouvert, et dans le magasin de la vente : un caissier qui encaisserait une
     * facture d'un autre magasin ne met pas cet argent dans son tiroir d'ici.
     */
    public SessionCaisse pourEncaissementImmediat(Long idCaissier, Long idSite) {
        if (idCaissier == null || idSite == null) {
            return null;
        }
        return sessionRepository.findByIdCaissierAndStatut(idCaissier, StatutSessionCaisse.OUVERTE)
                .filter(s -> idSite.equals(s.getSite().getId()))
                .orElse(null);
    }

    /**
     * Le tiroir ouvert a l'instant d'une vente faite hors ligne, meme s'il a ete ferme depuis :
     * l'argent est entre dans ce tiroir-la, et c'est celui-la qu'on a compte.
     */
    public SessionCaisse pourEncaissementDate(Long idCaissier, Long idSite, Instant quand) {
        if (idCaissier == null || idSite == null || quand == null) {
            return null;
        }
        return sessionRepository.couvrant(idCaissier, idSite, quand).stream().findFirst().orElse(null);
    }

    // --- Le calcul ----------------------------------------------------------------------------

    /** Ce que le tiroir doit contenir maintenant, d'apres les encaissements et les mouvements. */
    private record Contenu(Map<ModeReglement, BigDecimal> encaisse, Map<ModeReglement, Long> nombres,
                           BigDecimal fond,
                           BigDecimal sortiesEspeces, BigDecimal versementsEspeces,
                           BigDecimal sortiesCheques, BigDecimal versementsCheques,
                           int chequesSortis, List<MouvementCaisse> mouvements) {

        BigDecimal encaisse(ModeReglement mode) {
            return encaisse.getOrDefault(mode, BigDecimal.ZERO);
        }

        long nombre(ModeReglement mode) {
            return nombres.getOrDefault(mode, 0L);
        }

        BigDecimal especesAttendues() {
            return fond.add(encaisse(ModeReglement.ESPECES)).subtract(sortiesEspeces).subtract(versementsEspeces);
        }

        BigDecimal chequesAttendus() {
            return encaisse(ModeReglement.CHEQUE).subtract(sortiesCheques).subtract(versementsCheques);
        }

        int nombreChequesAttendus() {
            return (int) nombre(ModeReglement.CHEQUE) - chequesSortis;
        }
    }

    private Contenu contenu(SessionCaisse session) {
        Map<ModeReglement, BigDecimal> encaisse = new EnumMap<>(ModeReglement.class);
        Map<ModeReglement, Long> nombres = new EnumMap<>(ModeReglement.class);
        for (Object[] ligne : reglementRepository.totauxParModePourSession(session.getId())) {
            encaisse.put((ModeReglement) ligne[0], (BigDecimal) ligne[1]);
            nombres.put((ModeReglement) ligne[0], (Long) ligne[2]);
        }
        List<MouvementCaisse> mouvements = mouvementRepository.findAllBySessionIdOrderByDateMouvementAsc(session.getId());
        return new Contenu(encaisse, nombres, session.getFondOuverture(),
                somme(mouvements, TypeMouvementCaisse.SORTIE, ModeReglement.ESPECES),
                somme(mouvements, TypeMouvementCaisse.VERSEMENT, ModeReglement.ESPECES),
                somme(mouvements, TypeMouvementCaisse.SORTIE, ModeReglement.CHEQUE),
                somme(mouvements, TypeMouvementCaisse.VERSEMENT, ModeReglement.CHEQUE),
                mouvements.stream().filter(m -> m.getMode() == ModeReglement.CHEQUE)
                        .mapToInt(m -> m.getNombreCheques() == null ? 1 : m.getNombreCheques()).sum(),
                mouvements);
    }

    private static BigDecimal somme(List<MouvementCaisse> mouvements, TypeMouvementCaisse type, ModeReglement mode) {
        return mouvements.stream()
                .filter(m -> m.getType() == type && m.getMode() == mode)
                .map(MouvementCaisse::getMontant)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private RapportDto rapport(SessionCaisse session) {
        return rapport(session, session.getStatut() == StatutSessionCaisse.OUVERTE
                && Objects.equals(session.getIdCaissier(), cloisonnement.utilisateurCourant()));
    }

    /**
     * Le rapport d'une session deja chargee, pour une lecture de gestion : jamais a l'aveugle. Le
     * journal du jour en assemble plusieurs, et n'est ouvert qu'a ceux qui voient tous les tiroirs.
     */
    RapportDto rapportDeGestion(SessionCaisse session) {
        return rapport(session, false);
    }

    private RapportDto rapport(SessionCaisse session, boolean aveugle) {
        Contenu contenu = contenu(session);
        boolean validee = session.getStatut() == StatutSessionCaisse.VALIDEE;

        // Une caisse validee se lit sur ses chiffres figes ; les autres, sur ce qui est en base.
        BigDecimal especesAttendues = validee ? session.getEspecesAttendues() : contenu.especesAttendues();
        BigDecimal chequesAttendus = validee ? session.getChequesAttendusMontant() : contenu.chequesAttendus();
        Integer nombreChequesAttendus = validee ? session.getChequesAttendusNombre() : contenu.nombreChequesAttendus();

        TiroirDto especes = TiroirDto.builder()
                .mode(ModeReglement.ESPECES)
                .fond(session.getFondOuverture())
                .encaisse(contenu.encaisse(ModeReglement.ESPECES))
                .nombreEncaissements(contenu.nombre(ModeReglement.ESPECES))
                .sorties(contenu.sortiesEspeces())
                .versements(contenu.versementsEspeces())
                .attendu(especesAttendues)
                .declare(session.getEspecesDeclarees())
                .recu(session.getEspecesRecues())
                .ecartCaissier(difference(session.getEspecesDeclarees(), especesAttendues))
                .ecart(session.getEcartEspeces())
                .ecartRemise(difference(session.getEspecesRecues(), session.getEspecesDeclarees()))
                .build();
        TiroirDto cheques = TiroirDto.builder()
                .mode(ModeReglement.CHEQUE)
                .fond(BigDecimal.ZERO)
                .encaisse(contenu.encaisse(ModeReglement.CHEQUE))
                .nombreEncaissements(contenu.nombre(ModeReglement.CHEQUE))
                .sorties(contenu.sortiesCheques())
                .versements(contenu.versementsCheques())
                .attendu(chequesAttendus)
                .nombreAttendu(nombreChequesAttendus)
                .declare(session.getChequesDeclaresMontant())
                .nombreDeclare(session.getChequesDeclaresNombre())
                .recu(session.getChequesRecusMontant())
                .nombreRecu(session.getChequesRecusNombre())
                .ecartCaissier(difference(session.getChequesDeclaresMontant(), chequesAttendus))
                .ecart(session.getEcartCheques())
                .ecartRemise(difference(session.getChequesRecusMontant(), session.getChequesDeclaresMontant()))
                .build();
        if (aveugle) {
            especes.setEncaisse(null);
            especes.setNombreEncaissements(0);
            especes.setAttendu(null);
            cheques.setEncaisse(null);
            cheques.setNombreEncaissements(0);
            cheques.setAttendu(null);
            cheques.setNombreAttendu(null);
        }

        List<TotalParModeDto> autres = new ArrayList<>();
        for (ModeReglement mode : ModeReglement.values()) {
            if (!DANS_LE_TIROIR.contains(mode) && mode != ModeReglement.BON_ACHAT && contenu.nombre(mode) > 0) {
                autres.add(new TotalParModeDto(mode, contenu.encaisse(mode), contenu.nombre(mode)));
            }
        }
        TotalParModeDto bons = contenu.nombre(ModeReglement.BON_ACHAT) == 0 ? null
                : new TotalParModeDto(ModeReglement.BON_ACHAT, contenu.encaisse(ModeReglement.BON_ACHAT),
                contenu.nombre(ModeReglement.BON_ACHAT));
        BigDecimal total = contenu.encaisse().entrySet().stream()
                .filter(e -> e.getKey() != ModeReglement.BON_ACHAT)
                .map(Map.Entry::getValue)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal apresValidation = BigDecimal.ZERO;
        long nombreApresValidation = 0;
        if (validee) {
            Object[] tardifs = reglementRepository.arrivesApres(session.getId(), session.getValideeLe()).get(0);
            apresValidation = (BigDecimal) tardifs[0];
            nombreApresValidation = (Long) tardifs[1];
        }

        return RapportDto.builder()
                .session(enDto(session, billetage(session, MomentBilletage.OUVERTURE)))
                .aveugle(aveugle)
                .especes(especes)
                .cheques(cheques)
                .autres(aveugle ? List.of() : autres)
                .bonsAchat(aveugle ? null : bons)
                .totalEncaisse(aveugle ? null : total)
                .mouvements(contenu.mouvements().stream().map(MouvementDto::fromEntity).toList())
                .billetageCloture(lignes(billetage(session, MomentBilletage.CLOTURE)))
                .billetageReception(lignes(billetage(session, MomentBilletage.RECEPTION)))
                .commentaireCloture(session.getCommentaireCloture())
                .observationValidation(session.getObservationValidation())
                .encaisseApresValidation(apresValidation)
                .nombreApresValidation(nombreApresValidation)
                .build();
    }

    private static BigDecimal difference(BigDecimal a, BigDecimal b) {
        return a == null || b == null ? null : a.subtract(b);
    }

    // --- Les outils ---------------------------------------------------------------------------

    private Optional<SessionCaisse> maSession() {
        Long caissier = cloisonnement.utilisateurCourant();
        return caissier == null ? Optional.empty()
                : sessionRepository.findByIdCaissierAndStatut(caissier, StatutSessionCaisse.OUVERTE);
    }

    /**
     * Une session que l'appelant a le droit de lire : de son entreprise, et la sienne s'il n'est
     * que caissier. Un 404 plutot qu'un 403, comme partout : repondre « interdit » confirmerait
     * qu'elle existe.
     */
    private SessionCaisse session(Long idSession) {
        SessionCaisse session = sessionRepository.findById(idSession)
                .filter(s -> !cloisonnement.filtre()
                        || Objects.equals(s.getIdEntreprise(), cloisonnement.entrepriseCourante()))
                .filter(s -> siteCourant.voitTousLesSites()
                        || Objects.equals(s.getIdCaissier(), cloisonnement.utilisateurCourant()))
                .orElse(null);
        if (session == null) {
            throw new EntityNotFoundException("Aucune caisse avec l'identifiant " + idSession,
                    ErrorCodes.SESSION_CAISSE_NOT_FOUND);
        }
        return session;
    }

    private Entreprise entreprise() {
        Long id = cloisonnement.entrepriseCourante();
        return (id == null ? Optional.<Entreprise>empty() : entrepriseRepository.findById(id))
                .orElseThrow(() -> new EntityNotFoundException("Aucun commerce pour ce compte",
                        ErrorCodes.SESSION_CAISSE_NOT_FOUND));
    }

    private boolean caisseObligatoire(Long idEntreprise) {
        return idEntreprise != null && entrepriseRepository.findById(idEntreprise)
                .map(Entreprise::isCaisseObligatoire).orElse(false);
    }

    private BigDecimal seuil(Long idEntreprise) {
        return entrepriseRepository.findById(idEntreprise)
                .map(Entreprise::getSeuilEcartCaisse).orElse(BigDecimal.ZERO);
    }

    private SessionDto enDto(SessionCaisse session, List<LigneBilletage> billetageOuverture) {
        SessionDto dto = SessionDto.fromEntity(session, billetageOuverture);
        dto.setNomCaissier(nomDe(session.getIdCaissier()));
        dto.setNomValidateur(session.getIdValidateur() == null ? null : nomDe(session.getIdValidateur()));
        return dto;
    }

    private String nomDe(Long idUtilisateur) {
        return utilisateurRepository.findById(idUtilisateur)
                .map(u -> ((u.getPrenoms() == null ? "" : u.getPrenoms() + " ")
                        + (u.getNom() == null ? "" : u.getNom())).trim())
                .filter(StringUtils::hasText)
                .orElse("Caissier n° " + idUtilisateur);
    }

    private List<LigneBilletage> billetage(SessionCaisse session, MomentBilletage moment) {
        return billetageRepository.findAllBySessionIdAndMomentOrderByCoupureDesc(session.getId(), moment);
    }

    private static List<LigneBilletageDto> lignes(List<LigneBilletage> billetage) {
        return billetage.stream().map(LigneBilletageDto::fromEntity).toList();
    }

    private static String lien(SessionCaisse session) {
        return "/caisses/" + session.getId();
    }

    private static String texte(String valeur) {
        return StringUtils.hasText(valeur) ? valeur.trim() : null;
    }

    private static String libelle(ModeReglement mode) {
        return mode == ModeReglement.CHEQUE ? "chèques" : mode == ModeReglement.ESPECES ? "espèces" : mode == ModeReglement.XEN ? "Xen"
                : mode.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    /** 12 500, -2 000 : lisible dans une notification, sans pretendre a une devise. */
    static String formate(BigDecimal montant) {
        DecimalFormatSymbols symboles = DecimalFormatSymbols.getInstance(Locale.FRANCE);
        symboles.setGroupingSeparator(' ');
        return new DecimalFormat("#,##0.##", symboles).format(montant);
    }

    private InvalidEntityException dejaOuverte() {
        return new InvalidEntityException("Vous avez déjà une caisse ouverte",
                ErrorCodes.SESSION_CAISSE_NOT_VALID,
                List.of("Clôturez-la avant d'en ouvrir une autre"));
    }

    private InvalidEntityException pasDeCaisseOuverte() {
        return new InvalidEntityException("Vous n'avez pas de caisse ouverte",
                ErrorCodes.SESSION_CAISSE_NOT_VALID);
    }

    private record Cheques(int nombre, BigDecimal montant) {
    }

    /** Des cheques comptes : un nombre et un montant qui vont ensemble, ou rien. */
    private static Cheques cheques(Integer nombre, BigDecimal montant) {
        int n = nombre == null ? 0 : nombre;
        BigDecimal m = montant == null ? BigDecimal.ZERO : montant;
        if (n < 0 || m.signum() < 0) {
            throw new InvalidEntityException("Les chèques comptés sont positifs ou nuls",
                    ErrorCodes.SESSION_CAISSE_NOT_VALID);
        }
        if ((n == 0) != (m.signum() == 0)) {
            throw new InvalidEntityException("Le nombre et le montant des chèques vont ensemble",
                    ErrorCodes.SESSION_CAISSE_NOT_VALID,
                    List.of(n + " chèque(s) pour " + formate(m)));
        }
        return new Cheques(n, m);
    }

    private List<LigneBilletageDto> billetageValide(List<LigneBilletageDto> billetage) {
        if (billetage == null) {
            return List.of();
        }
        List<String> erreurs = new ArrayList<>();
        Set<BigDecimal> vues = new HashSet<>();
        List<LigneBilletageDto> retenues = new ArrayList<>();
        for (LigneBilletageDto ligne : billetage) {
            if (ligne == null || ligne.getCoupure() == null || ligne.getCoupure().signum() <= 0) {
                erreurs.add("Chaque ligne du billetage porte une coupure positive");
                continue;
            }
            if (ligne.getQuantite() == null || ligne.getQuantite() < 0) {
                erreurs.add("La quantité de la coupure " + ligne.getCoupure().toPlainString()
                        + " doit être positive ou nulle");
                continue;
            }
            // 5000 et 5000.00 sont la meme coupure : la comparer sans son echelle.
            if (!vues.add(ligne.getCoupure().stripTrailingZeros())) {
                erreurs.add("La coupure " + ligne.getCoupure().toPlainString() + " apparaît deux fois");
                continue;
            }
            retenues.add(ligne);
        }
        if (!erreurs.isEmpty()) {
            throw new InvalidEntityException("Le billetage est invalide", ErrorCodes.SESSION_CAISSE_NOT_VALID, erreurs);
        }
        return retenues;
    }

    /**
     * Un montant compte : le total du billetage, controle par le montant annonce s'il y en a un.
     * Sans billetage, le montant annonce seul.
     */
    private static BigDecimal montantCompte(BigDecimal annonce, List<LigneBilletageDto> billetage, String quoi) {
        if (billetage.isEmpty()) {
            if (annonce == null || annonce.signum() < 0) {
                throw new InvalidEntityException(quoi + " : le montant doit être positif ou nul",
                        ErrorCodes.SESSION_CAISSE_NOT_VALID,
                        List.of("Indiquez le montant, ou comptez-le coupure par coupure"));
            }
            return annonce;
        }
        BigDecimal compte = total(billetage);
        if (annonce != null && annonce.compareTo(compte) != 0) {
            throw new InvalidEntityException(quoi + " : le montant annoncé ne correspond pas au billetage",
                    ErrorCodes.SESSION_CAISSE_NOT_VALID,
                    List.of("Montant annoncé : " + annonce.toPlainString()
                            + ", billetage : " + compte.toPlainString()));
        }
        return compte;
    }

    static BigDecimal total(List<LigneBilletageDto> billetage) {
        return billetage.stream()
                .map(l -> l.getCoupure().multiply(BigDecimal.valueOf(l.getQuantite())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private List<LigneBilletage> enregistrerBilletage(SessionCaisse session, MomentBilletage moment,
                                                      List<LigneBilletageDto> billetage) {
        List<LigneBilletage> lignes = billetage.stream()
                // Une coupure comptee a zero n'apprend rien : ne pas l'ecrire.
                .filter(l -> l.getQuantite() > 0)
                .map(l -> {
                    LigneBilletage ligne = new LigneBilletage();
                    ligne.setSession(session);
                    ligne.setMoment(moment);
                    ligne.setCoupure(l.getCoupure());
                    ligne.setQuantite(l.getQuantite());
                    return ligne;
                })
                .sorted((a, b) -> b.getCoupure().compareTo(a.getCoupure()))
                .toList();
        return billetageRepository.saveAll(lignes);
    }
}
