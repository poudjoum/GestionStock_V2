package com.jumpy.tech.gestionstock.gestiondestock.caisse;

import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.LigneBilletageDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.OuvertureDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.SessionDto;
import com.jumpy.tech.gestionstock.gestiondestock.config.security.Cloisonnement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.LigneBilletage;
import com.jumpy.tech.gestionstock.gestiondestock.entities.MomentBilletage;
import com.jumpy.tech.gestionstock.gestiondestock.entities.SessionCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Site;
import com.jumpy.tech.gestionstock.gestiondestock.entities.StatutSessionCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.exception.ErrorCodes;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import com.jumpy.tech.gestionstock.gestiondestock.repository.LigneBilletageRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.SessionCaisseRepository;
import com.jumpy.tech.gestionstock.gestiondestock.site.SiteCourant;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Les tiroirs de caisse : leur ouverture, et le rattachement de chaque encaissement au sien.
 *
 * La cloture, les sorties, les versements et la validation du gerant viennent s'y ajouter ; ce
 * premier temps pose ce dont tout le reste depend — savoir dans quel tiroir l'argent est entre.
 */
@Service
@Slf4j
public class SessionsDeCaisse {

    private final SessionCaisseRepository sessionRepository;
    private final LigneBilletageRepository billetageRepository;
    private final Cloisonnement cloisonnement;
    private final SiteCourant siteCourant;

    public SessionsDeCaisse(SessionCaisseRepository sessionRepository,
                            LigneBilletageRepository billetageRepository,
                            Cloisonnement cloisonnement,
                            SiteCourant siteCourant) {
        this.sessionRepository = sessionRepository;
        this.billetageRepository = billetageRepository;
        this.cloisonnement = cloisonnement;
        this.siteCourant = siteCourant;
    }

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
        BigDecimal fond = fondDOuverture(demande == null ? null : demande.getFond(), billetage);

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
        return SessionDto.fromEntity(session, lignes);
    }

    /** Le tiroir ouvert du caissier connecte, s'il en a un. */
    public Optional<SessionDto> maSessionOuverte() {
        Long caissier = cloisonnement.utilisateurCourant();
        if (caissier == null) {
            return Optional.empty();
        }
        return sessionRepository.findByIdCaissierAndStatut(caissier, StatutSessionCaisse.OUVERTE)
                .map(s -> SessionDto.fromEntity(s, billetageRepository
                        .findAllBySessionIdAndMomentOrderByCoupureDesc(s.getId(), MomentBilletage.OUVERTURE)));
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

    private InvalidEntityException dejaOuverte() {
        return new InvalidEntityException("Vous avez déjà une caisse ouverte",
                ErrorCodes.SESSION_CAISSE_NOT_VALID,
                List.of("Clôturez-la avant d'en ouvrir une autre"));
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

    private BigDecimal fondDOuverture(BigDecimal annonce, List<LigneBilletageDto> billetage) {
        if (billetage.isEmpty()) {
            if (annonce == null || annonce.signum() < 0) {
                throw new InvalidEntityException("Le fond de caisse doit être positif ou nul",
                        ErrorCodes.SESSION_CAISSE_NOT_VALID,
                        List.of("Indiquez le fond, ou comptez-le coupure par coupure"));
            }
            return annonce;
        }
        BigDecimal compte = total(billetage);
        if (annonce != null && annonce.compareTo(compte) != 0) {
            throw new InvalidEntityException("Le fond annoncé ne correspond pas au billetage",
                    ErrorCodes.SESSION_CAISSE_NOT_VALID,
                    List.of("Fond annoncé : " + annonce.toPlainString()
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
