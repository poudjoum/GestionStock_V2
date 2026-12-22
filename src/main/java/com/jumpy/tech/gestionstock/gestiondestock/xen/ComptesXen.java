package com.jumpy.tech.gestionstock.gestiondestock.xen;

import com.jumpy.tech.gestionstock.gestiondestock.config.security.Cloisonnement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Entreprise;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Facture;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ReglagesPlateforme;
import com.jumpy.tech.gestionstock.gestiondestock.exception.EntityNotFoundException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.ErrorCodes;
import com.jumpy.tech.gestionstock.gestiondestock.repository.EntrepriseRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.FactureRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.PaiementXenRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.ReglagesPlateformeRepository;
import com.jumpy.tech.gestionstock.gestiondestock.xen.PasserelleXen.XenException;
import com.jumpy.tech.gestionstock.gestiondestock.xen.XenDtos.CompteXenDto;
import com.jumpy.tech.gestionstock.gestiondestock.xen.XenDtos.EtatXenDto;
import com.jumpy.tech.gestionstock.gestiondestock.xen.XenDtos.MouvementXenDto;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Le compte Xen d'un commerce, et celui de l'editeur.
 *
 * L'argent n'est pas ici : il est chez Xen, et c'est la qu'on lit le solde. GestionStock ne garde que
 * le numero du gerant, la personne qui peut le retirer.
 */
@Service
@Slf4j
public class ComptesXen {

    private static final int MOUVEMENTS = 100;

    private final PasserelleXen xen;
    private final EntrepriseRepository entreprises;
    private final ReglagesPlateformeRepository reglages;
    private final PaiementXenRepository paiements;
    private final FactureRepository factures;
    private final Cloisonnement cloisonnement;

    public ComptesXen(PasserelleXen xen, EntrepriseRepository entreprises, ReglagesPlateformeRepository reglages,
                      PaiementXenRepository paiements, FactureRepository factures, Cloisonnement cloisonnement) {
        this.xen = xen;
        this.entreprises = entreprises;
        this.reglages = reglages;
        this.paiements = paiements;
        this.factures = factures;
        this.cloisonnement = cloisonnement;
    }

    /** Ce que la caisse doit savoir pour proposer Xen, sans rien dire du solde. */
    public EtatXenDto etat() {
        Long id = cloisonnement.entrepriseCourante();
        return new EtatXenDto(xen.active(), xen.active() && id != null
                && entreprises.findById(id).map(Entreprise::getXenNumeroGerant).filter(StringUtils::hasText).isPresent());
    }

    public CompteXenDto mien() {
        Entreprise entreprise = mienne();
        if (!xen.active() || !StringUtils.hasText(entreprise.getXenNumeroGerant())) {
            return new CompteXenDto(xen.active(), null, null, List.of());
        }
        PasserelleXen.Compte compte = demander(() -> xen.releve(PaiementsXen.commerce(entreprise.getId()), MOUVEMENTS));
        return new CompteXenDto(true, entreprise.getXenNumeroGerant(), compte.solde(),
                expliquer(entreprise.getId(), compte.mouvements()));
    }

    /** Active Xen, ou change le numero du gerant : c'est ce numero qui pourra retirer l'argent. */
    public CompteXenDto activer(String numero) {
        Entreprise entreprise = mienne();
        String lu = NumeroXen.lire(numero);
        String nom = entreprise.getNom().length() > 120 ? entreprise.getNom().substring(0, 120) : entreprise.getNom();
        demander(() -> xen.declarer(PaiementsXen.commerce(entreprise.getId()), nom, lu));
        entreprise.setXenNumeroGerant(lu);
        entreprises.save(entreprise);
        log.info("Compte Xen du commerce {} rattaché à un numéro de gérant", entreprise.getId());
        return mien();
    }

    /** N'encaisse plus avec Xen. Le compte et son argent restent chez Xen, au gerant. */
    public CompteXenDto desactiver() {
        Entreprise entreprise = mienne();
        entreprise.setXenNumeroGerant(null);
        entreprises.save(entreprise);
        return mien();
    }

    // --- l'editeur ----------------------------------------------------------------------------

    public CompteXenDto editeur() {
        exigerLEditeur();
        String numero = reglages().getXenNumeroEditeur();
        if (!xen.active() || !StringUtils.hasText(numero)) {
            return new CompteXenDto(xen.active(), null, null, List.of());
        }
        PasserelleXen.Compte compte = demander(() -> xen.releve(PaiementsXen.COMMERCE_EDITEUR, MOUVEMENTS));
        return new CompteXenDto(true, numero, compte.solde(), compte.mouvements().stream()
                .map(m -> new MouvementXenDto(m.type(), m.reference(), m.date(), m.montant(), null, null, null, null, null))
                .toList());
    }

    public CompteXenDto activerEditeur(String numero) {
        exigerLEditeur();
        String lu = NumeroXen.lire(numero);
        demander(() -> xen.declarer(PaiementsXen.COMMERCE_EDITEUR, "GestionStock (abonnements)", lu));
        ReglagesPlateforme r = reglages();
        r.setXenNumeroEditeur(lu);
        reglages.save(r);
        return editeur();
    }

    /** L'abonnement se paie-t-il avec Xen ? */
    public boolean abonnementPayable() {
        return xen.active() && StringUtils.hasText(reglages().getXenNumeroEditeur());
    }

    // --- outils -------------------------------------------------------------------------------

    /** Un mouvement de Xen ne dit qu'une reference : on y remet la facture et le client. */
    private List<MouvementXenDto> expliquer(Long idEntreprise, List<PasserelleXen.Mouvement> mouvements) {
        List<String> references = mouvements.stream().map(PasserelleXen.Mouvement::reference).filter(Objects::nonNull).toList();
        Map<String, PaiementXen> connus = new HashMap<>();
        if (!references.isEmpty()) {
            for (PaiementXen p : paiements.parReferences(idEntreprise, references)) {
                connus.put(p.getReference(), p);
                if (p.getReferenceRemboursement() != null) {
                    connus.put(p.getReferenceRemboursement(), p);
                }
            }
        }
        Map<Long, Facture> parId = factures.findAllById(connus.values().stream().map(PaiementXen::getIdFacture)
                .filter(Objects::nonNull).distinct().toList()).stream()
                .collect(Collectors.toMap(Facture::getId, Function.identity()));
        return mouvements.stream().map(m -> {
            PaiementXen p = m.reference() == null ? null : connus.get(m.reference());
            if (p == null) {
                return new MouvementXenDto(m.type(), m.reference(), m.date(), m.montant(), null, null, null, null, null);
            }
            Facture f = p.getIdFacture() == null ? null : parId.get(p.getIdFacture());
            boolean encaissement = m.montant().signum() > 0;
            BigDecimal commission = encaissement ? p.getMontant().subtract(m.montant()) : null;
            return new MouvementXenDto(m.type(), m.reference(), m.date(), m.montant(), p.getIdFacture(),
                    f == null ? null : f.getNumero(), p.getNumeroClient(), p.getMontant(), commission);
        }).toList();
    }

    private <T> T demander(java.util.function.Supplier<T> appel) {
        try {
            return appel.get();
        } catch (XenException e) {
            throw PaiementsXen.traduire(e);
        }
    }

    private Entreprise mienne() {
        Long id = cloisonnement.entrepriseCourante();
        return (id == null ? java.util.Optional.<Entreprise>empty() : entreprises.findById(id))
                .orElseThrow(() -> new EntityNotFoundException("Ce compte n'est rattaché à aucun commerce",
                        ErrorCodes.ENTREPRISE_NOT_FOUND));
    }

    private ReglagesPlateforme reglages() {
        return reglages.findById(ReglagesPlateforme.UNIQUE).orElseGet(ReglagesPlateforme::new);
    }

    private void exigerLEditeur() {
        if (!cloisonnement.estSuperAdmin()) {
            throw new AccessDeniedException("Seul l'éditeur gère ce compte");
        }
    }
}
