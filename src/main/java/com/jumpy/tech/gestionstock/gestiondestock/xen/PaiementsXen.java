package com.jumpy.tech.gestionstock.gestiondestock.xen;

import com.jumpy.tech.gestionstock.gestiondestock.abonnement.Abonnements;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionsDeCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.config.security.Cloisonnement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Entreprise;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Facture;
import com.jumpy.tech.gestionstock.gestiondestock.entities.FormuleAbonnement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ReglagesPlateforme;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Reglement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.SessionCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.entities.StatutSessionCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Vente;
import com.jumpy.tech.gestionstock.gestiondestock.exception.AccesRefuseException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.EntityNotFoundException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.ErrorCodes;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import com.jumpy.tech.gestionstock.gestiondestock.repository.EntrepriseRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.FactureRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.PaiementXenRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.ReglagesPlateformeRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.ReglementRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.SessionCaisseRepository;
import com.jumpy.tech.gestionstock.gestiondestock.xen.PasserelleXen.XenException;
import com.jumpy.tech.gestionstock.gestiondestock.xen.XenDtos.PaiementXenDto;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Le paiement avec Xen, du QR au reglement.
 *
 * La facture existe avant le QR : il porte donc le montant exact. Le client l'accepte dans son
 * application, Xen bloque l'argent, GestionStock l'encaisse aussitot et ecrit le reglement. Xen fait
 * foi : tant qu'il n'a pas dit « encaisse », rien n'est regle ici.
 *
 * <b>Rien ne se perd.</b> La demande est ecrite avant l'appel, et chaque etape se rejoue. Si la
 * caisse se ferme au milieu, la reprise automatique termine : elle encaisse ce qui a ete accepte, ou
 * constate que le QR a expire. Les appels a Xen se font hors transaction, pour ne pas tenir la base
 * pendant qu'un serveur distant reflechit.
 */
@Service
@Slf4j
public class PaiementsXen {

    /** Le compte Xen de l'editeur ; ceux des commerces portent leur identifiant, un nombre. */
    static final String COMMERCE_EDITEUR = "editeur";

    /** Au-dela, une demande restee sans reference ne l'aura jamais : personne n'a vu son QR. */
    private static final Duration SANS_REPONSE = Duration.ofMinutes(2);

    private final PasserelleXen xen;
    private final PaiementXenRepository paiements;
    private final FactureRepository factures;
    private final ReglementRepository reglements;
    private final SessionCaisseRepository sessions;
    private final EntrepriseRepository entreprises;
    private final ReglagesPlateformeRepository reglages;
    private final SessionsDeCaisse sessionsDeCaisse;
    private final Abonnements abonnements;
    private final Cloisonnement cloisonnement;
    private final TransactionTemplate transaction;

    public PaiementsXen(PasserelleXen xen, PaiementXenRepository paiements, FactureRepository factures,
                        ReglementRepository reglements, SessionCaisseRepository sessions,
                        EntrepriseRepository entreprises, ReglagesPlateformeRepository reglages,
                        SessionsDeCaisse sessionsDeCaisse, Abonnements abonnements, Cloisonnement cloisonnement,
                        PlatformTransactionManager transactions) {
        this.xen = xen;
        this.paiements = paiements;
        this.factures = factures;
        this.reglements = reglements;
        this.sessions = sessions;
        this.entreprises = entreprises;
        this.reglages = reglages;
        this.sessionsDeCaisse = sessionsDeCaisse;
        this.abonnements = abonnements;
        this.cloisonnement = cloisonnement;
        this.transaction = new TransactionTemplate(transactions);
    }

    // --- demander -----------------------------------------------------------------------------

    /**
     * Le QR qui regle ce qui reste du sur une facture.
     *
     * Un QR encore valable est rendu tel quel : rouvrir l'ecran ne doit pas en creer un second, que
     * deux personnes paieraient.
     */
    public PaiementXenDto demanderPourFacture(Long idFacture) {
        PaiementXen enCours = dans(() -> {
            facture(idFacture);
            return paiements.findFirstByIdFactureAndStatut(idFacture, StatutPaiementXen.EN_ATTENTE).orElse(null);
        });
        if (enCours != null && enCours.getReference() != null) {
            PaiementXen suivi = synchroniser(enCours);
            if (suivi.getStatut() == StatutPaiementXen.EN_ATTENTE || suivi.getStatut() == StatutPaiementXen.PAYE) {
                return dto(suivi);
            }
        } else if (enCours != null) {
            echouer(enCours.getId(), "Xen n'avait pas répondu");
        }

        return envoyer(dans(() -> {
            Facture facture = facture(idFacture);
            Entreprise entreprise = entreprise(facture.getIdEntreprise());
            if (!StringUtils.hasText(entreprise.getXenNumeroGerant())) {
                throw invalide("Ce commerce n'encaisse pas encore avec Xen",
                        "L'administrateur l'active dans « Compte Xen »");
            }
            if (facture.isAnnulee()) {
                throw invalide("Une facture annulée ne se règle pas");
            }
            BigDecimal reste = facture.getTotalTtc().subtract(reglements.totalReglePour(idFacture));
            if (reste.signum() <= 0) {
                throw invalide("Cette facture est déjà réglée");
            }
            PaiementXen paiement = nouveau(facture.getIdEntreprise(), UsageXen.VENTE, reste);
            paiement.setIdFacture(idFacture);
            Vente vente = facture.getVente();
            Long idSite = vente == null || vente.getSite() == null ? null : vente.getSite().getId();
            SessionCaisse tiroir = sessionsDeCaisse.pourEncaissementImmediat(paiement.getIdCaissier(), idSite);
            paiement.setIdSessionCaisse(tiroir == null ? null : tiroir.getId());
            return paiements.saveAndFlush(paiement);
        }));
    }

    /** L'abonnement du commerce connecte, paye par QR ou par une demande envoyee a un numero Xen. */
    public PaiementXenDto demanderPourAbonnement(FormuleAbonnement formule, String numero) {
        Long idEntreprise = cloisonnement.entrepriseCourante();
        if (idEntreprise == null) {
            throw new EntityNotFoundException("Ce compte n'est rattaché à aucun commerce", ErrorCodes.ENTREPRISE_NOT_FOUND);
        }
        if (formule == null) {
            throw invalide("Choisissez la formule : mensuelle ou annuelle");
        }
        String destinataire = StringUtils.hasText(numero) ? NumeroXen.lire(numero) : null;
        PaiementXen enCours = paiements.findFirstByIdEntrepriseAndUsageAndStatut(idEntreprise, UsageXen.ABONNEMENT,
                StatutPaiementXen.EN_ATTENTE).orElse(null);
        if (enCours != null) {
            // Une autre formule, un autre numero : la demande d'avant se retire. Deja payee, elle reste.
            PaiementXen retire = retirer(enCours);
            if (retire.getStatut() == StatutPaiementXen.PAYE || retire.getStatut() == StatutPaiementXen.EN_ATTENTE) {
                return dto(retire);
            }
        }
        PaiementXen paiement = dans(() -> {
            ReglagesPlateforme r = reglages.findById(ReglagesPlateforme.UNIQUE).orElseGet(ReglagesPlateforme::new);
            BigDecimal prix = formule == FormuleAbonnement.MENSUELLE ? r.getPrixMensuel() : r.getPrixAnnuel();
            if (!StringUtils.hasText(r.getXenNumeroEditeur()) || prix == null || prix.signum() <= 0) {
                throw invalide("L'abonnement ne se paie pas encore avec Xen", "Suivez les instructions de paiement");
            }
            PaiementXen p = nouveau(idEntreprise, UsageXen.ABONNEMENT, prix);
            p.setFormule(formule);
            p.setNumeroClient(destinataire);
            return paiements.saveAndFlush(p);
        });
        return envoyer(paiement);
    }

    private PaiementXen nouveau(Long idEntreprise, UsageXen usage, BigDecimal du) {
        PaiementXen paiement = new PaiementXen();
        paiement.setIdEntreprise(idEntreprise);
        paiement.setUsage(usage);
        // Le franc CFA n'a pas de centimes : une facture de 2 443,40 F se paie 2 443 F, et se solde.
        paiement.setMontant(du.setScale(0, RoundingMode.HALF_UP).max(BigDecimal.ONE));
        paiement.setMontantRegle(du);
        paiement.setCle("gs-" + UUID.randomUUID());
        paiement.setStatut(StatutPaiementXen.EN_ATTENTE);
        paiement.setIdCaissier(cloisonnement.utilisateurCourant());
        Authentication compte = SecurityContextHolder.getContext().getAuthentication();
        paiement.setDemandePar(compte == null ? null : compte.getName());
        return paiement;
    }

    private PaiementXenDto envoyer(PaiementXen paiement) {
        try {
            return dto(soumettre(paiement));
        } catch (XenException e) {
            // Sans reponse, un QR que personne n'a vu ne sera jamais paye : on l'oublie. Une demande
            // envoyee a un numero, elle, est peut-etre arrivee : la reprise la retrouvera.
            if (e.refus() || paiement.getNumeroClient() == null) {
                echouer(paiement.getId(), e.getMessage());
            }
            throw traduire(e);
        }
    }

    /** Fait la demande a Xen, ou la refait : la cle est la meme, Xen rend alors la premiere. */
    private PaiementXen soumettre(PaiementXen paiement) {
        PasserelleXen.Etat etat = xen.demander(dans(() -> demande(paiement)));
        return dans(() -> {
            PaiementXen p = verrouiller(paiement.getId());
            p.setReference(etat.reference());
            p.setExpireLe(etat.expireLe());
            return paiements.save(p);
        });
    }

    private PasserelleXen.Demande demande(PaiementXen p) {
        if (p.getUsage() == UsageXen.VENTE) {
            String numero = factures.findById(p.getIdFacture()).orElseThrow().getNumero();
            return new PasserelleXen.Demande(p.getCle(), commerce(p.getIdEntreprise()), numero, "Facture " + numero,
                    null, p.getMontant());
        }
        String periode = p.getFormule() == FormuleAbonnement.MENSUELLE ? "un mois" : "un an";
        return new PasserelleXen.Demande(p.getCle(), COMMERCE_EDITEUR, "ABO-" + p.getIdEntreprise() + "-" + p.getId(),
                tronquer("Abonnement GestionStock, " + periode + " - " + entreprise(p.getIdEntreprise()).getNom(), 200),
                p.getNumeroClient(), p.getMontant());
    }

    // --- suivre et annuler --------------------------------------------------------------------

    /** Ou en est le paiement, en le demandant a Xen. La caisse l'appelle toutes les deux secondes. */
    public PaiementXenDto suivre(Long id) {
        return dto(synchroniser(accessible(id)));
    }

    /**
     * Retire le QR. Si le client vient de payer, le paiement reste : la reponse le dit, et la caisse
     * n'encaisse pas une seconde fois.
     */
    public PaiementXenDto annuler(Long id) {
        return dto(retirer(accessible(id)));
    }

    private PaiementXen retirer(PaiementXen paiement) {
        if (paiement.getStatut() != StatutPaiementXen.EN_ATTENTE) {
            return paiement;
        }
        if (paiement.getReference() == null) {
            if (paiement.getNumeroClient() == null) {
                return echouer(paiement.getId(), "Xen n'avait pas répondu");
            }
            try {
                paiement = soumettre(paiement);
            } catch (XenException e) {
                if (e.refus()) {
                    return echouer(paiement.getId(), e.getMessage());
                }
                throw traduire(e);
            }
        }
        try {
            return appliquer(paiement.getId(), xen.annuler(paiement.getReference()));
        } catch (XenException e) {
            if (!e.refus()) {
                // Sans reponse, on ne sait pas si le client a paye : annuler ici ferait payer deux fois.
                throw traduire(e);
            }
            return synchroniser(paiement);
        }
    }

    /** Aligne le paiement sur ce qu'en dit Xen, et fait l'etape qui manque. */
    PaiementXen synchroniser(PaiementXen paiement) {
        if (paiement.getStatut() != StatutPaiementXen.EN_ATTENTE || paiement.getReference() == null) {
            return paiement;
        }
        try {
            PasserelleXen.Etat etat = xen.lire(paiement.getReference());
            if ("HELD".equals(etat.statut())) {
                etat = attendu(paiement) ? xen.encaisser(paiement.getReference(), paiement.getMontant())
                        : xen.annuler(paiement.getReference());
            }
            return appliquer(paiement.getId(), etat);
        } catch (XenException e) {
            log.warn("Paiement Xen {} : {}, on réessaiera", paiement.getReference(), e.getMessage());
            // Un autre passage a pu finir pendant ce temps — et c'est alors lui que Xen nous oppose.
            return paiements.findById(paiement.getId()).orElse(paiement);
        }
    }

    /** La facture attend-elle encore cet argent ? Sinon il est rendu, plutot qu'encaisse pour rien. */
    private boolean attendu(PaiementXen paiement) {
        if (paiement.getUsage() == UsageXen.ABONNEMENT) {
            return true;
        }
        return dans(() -> factures.findById(paiement.getIdFacture())
                .filter(f -> !f.isAnnulee())
                .map(f -> f.getTotalTtc().subtract(reglements.totalReglePour(f.getId())))
                .filter(reste -> reste.compareTo(paiement.getMontantRegle()) >= 0)
                .isPresent());
    }

    private PaiementXen appliquer(Long id, PasserelleXen.Etat etat) {
        return dans(() -> {
            PaiementXen p = verrouiller(id);
            if (p.getStatut() != StatutPaiementXen.EN_ATTENTE) {
                // Un autre passage a fini avant nous.
                return p;
            }
            if (etat.numeroClient() != null) {
                p.setNumeroClient(etat.numeroClient());
            }
            switch (etat.statut()) {
                case "CAPTURED" -> {
                    p.setStatut(StatutPaiementXen.PAYE);
                    if (p.getUsage() == UsageXen.VENTE) {
                        p.setIdReglement(ecrireLeReglement(p));
                    } else {
                        p.setIdPaiementAbonnement(abonnements.enregistrerPaiementXen(p.getIdEntreprise(),
                                p.getFormule(), p.getMontant(), p.getReference(), p.getDemandePar()));
                    }
                    log.info("Paiement Xen {} encaissé : {} F", p.getReference(), p.getMontant());
                }
                case "CANCELLED" -> p.setStatut(StatutPaiementXen.ANNULE);
                case "EXPIRED" -> p.setStatut(StatutPaiementXen.EXPIRE);
                case "DECLINED" -> p.setStatut(StatutPaiementXen.REFUSE);
                default -> {
                    // En attente du client, ou ecriture en cours chez Xen.
                }
            }
            return paiements.save(p);
        });
    }

    private Long ecrireLeReglement(PaiementXen p) {
        Reglement reglement = new Reglement();
        reglement.setFacture(factures.findById(p.getIdFacture()).orElseThrow());
        reglement.setMontant(p.getMontantRegle());
        reglement.setMode(ModeReglement.XEN);
        reglement.setReference(p.getReference());
        reglement.setDateReglement(Instant.now());
        reglement.setIdEntreprise(p.getIdEntreprise());
        reglement.setIdCaissier(p.getIdCaissier());
        // Le tiroir a pu se fermer entre-temps : on n'ajoute rien a un rapport deja compte.
        if (p.getIdSessionCaisse() != null) {
            sessions.findById(p.getIdSessionCaisse())
                    .filter(s -> s.getStatut() == StatutSessionCaisse.OUVERTE)
                    .ifPresent(reglement::setSession);
        }
        return reglements.save(reglement).getId();
    }

    /**
     * Termine ce que la caisse n'a pas vu finir : un ecran ferme, un poste eteint juste apres l'accord
     * du client. Sans cela, son argent resterait bloque chez Xen.
     */
    @Scheduled(fixedDelayString = "${app.xen.repriseMs:30000}", initialDelayString = "${app.xen.repriseMs:30000}")
    public void reprendre() {
        if (!xen.active()) {
            return;
        }
        for (PaiementXen paiement : paiements.findAllByStatutOrderByIdAsc(StatutPaiementXen.EN_ATTENTE)) {
            try {
                if (paiement.getReference() != null) {
                    synchroniser(paiement);
                } else if (paiement.getCreationDate().isBefore(Instant.now().minus(SANS_REPONSE))) {
                    retirer(paiement);
                }
            } catch (RuntimeException e) {
                // Un paiement qui echoue n'empeche pas de reprendre les autres.
                log.error("Reprise du paiement Xen {} : {}", paiement.getId(), e.getMessage());
            }
        }
    }

    // --- rembourser ---------------------------------------------------------------------------

    /**
     * Rend au client l'argent d'un reglement qu'on reprend. Dans la transaction de l'appelant : si
     * Xen refuse, le reglement reste. Le montant rendu est entier ; la commission de Xen, elle, reste
     * a la charge du commerce.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void rembourser(Reglement reglement) {
        PaiementXen trouve = paiements.findFirstByIdReglement(reglement.getId()).orElseThrow(() -> invalide(
                "Ce règlement Xen n'a pas de paiement connu : il ne peut pas être repris ici"));
        PaiementXen p = verrouiller(trouve.getId());
        if (p.getStatut() == StatutPaiementXen.REMBOURSE) {
            return;
        }
        try {
            p.setReferenceRemboursement(xen.rembourser(p.getCle() + "-R", commerce(p.getIdEntreprise()),
                    p.getNumeroClient(), p.getMontant(),
                    "Remboursement de la facture " + reglement.getFacture().getNumero()));
        } catch (XenException e) {
            if (e.refus()) {
                throw invalide("Xen refuse le remboursement : " + e.getMessage(),
                        "Le compte Xen du commerce doit contenir " + p.getMontant().toPlainString()
                                + " F. Le gérant peut l'alimenter depuis son application Xen.");
            }
            throw traduire(e);
        }
        p.setStatut(StatutPaiementXen.REMBOURSE);
        paiements.save(p);
        log.info("Paiement Xen {} remboursé au client", p.getReference());
    }

    // --- outils -------------------------------------------------------------------------------

    static String commerce(Long idEntreprise) {
        return String.valueOf(idEntreprise);
    }

    static RuntimeException traduire(XenException e) {
        return e.refus() ? invalide(e.getMessage())
                : new AccesRefuseException(e.getMessage() + ". Réessayez dans un instant.",
                        ErrorCodes.XEN_INJOIGNABLE, List.of(), 503);
    }

    static InvalidEntityException invalide(String message, String... details) {
        return new InvalidEntityException(message, ErrorCodes.PAIEMENT_XEN_NOT_VALID, List.of(details));
    }

    private PaiementXen echouer(Long id, String motif) {
        return dans(() -> {
            PaiementXen p = verrouiller(id);
            if (p.getStatut() == StatutPaiementXen.EN_ATTENTE && p.getReference() == null) {
                p.setStatut(StatutPaiementXen.ECHOUE);
                p.setMotif(tronquer(motif, 300));
            }
            return paiements.save(p);
        });
    }

    private PaiementXen accessible(Long id) {
        PaiementXen p = paiements.findById(id).orElseThrow(() -> new EntityNotFoundException(
                "Aucun paiement Xen avec l'identifiant " + id, ErrorCodes.PAIEMENT_XEN_NOT_FOUND));
        cloisonnement.verifierAcces(p.getIdEntreprise(), "paiement Xen", id);
        return p;
    }

    private PaiementXen verrouiller(Long id) {
        return paiements.verrouiller(id).orElseThrow();
    }

    private Facture facture(Long id) {
        Facture facture = factures.findById(id).orElseThrow(() -> new EntityNotFoundException(
                "Aucune facture avec l'identifiant " + id + " n'a été trouvée", ErrorCodes.VENTE_NOT_FOUND));
        cloisonnement.verifierAcces(facture.getIdEntreprise(), "facture", id);
        return facture;
    }

    private Entreprise entreprise(Long id) {
        return entreprises.findById(id).orElseThrow(() -> new EntityNotFoundException(
                "Aucun commerce avec l'identifiant " + id, ErrorCodes.ENTREPRISE_NOT_FOUND));
    }

    private PaiementXenDto dto(PaiementXen p) {
        return new PaiementXenDto(p.getId(), p.getUsage(), p.getIdFacture(), p.getMontant(), p.getReference(),
                p.getReference() == null ? null : xen.adresseAPayer(p.getReference()), p.getStatut(),
                p.getExpireLe(), p.getNumeroClient(), p.getMotif(), p.getIdReglement());
    }

    private static String tronquer(String texte, int longueur) {
        return texte == null || texte.length() <= longueur ? texte : texte.substring(0, longueur);
    }

    private <T> T dans(Supplier<T> travail) {
        return transaction.execute(statut -> travail.get());
    }
}
