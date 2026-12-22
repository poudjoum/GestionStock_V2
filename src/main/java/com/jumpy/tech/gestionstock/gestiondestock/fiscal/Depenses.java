package com.jumpy.tech.gestionstock.gestiondestock.fiscal;

import com.jumpy.tech.gestionstock.gestiondestock.entities.Entreprise;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement;
import com.jumpy.tech.gestionstock.gestiondestock.exception.EntityNotFoundException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.ErrorCodes;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.DepenseDto;
import com.jumpy.tech.gestionstock.gestiondestock.promotion.Calendrier;
import com.jumpy.tech.gestionstock.gestiondestock.repository.DepenseRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.ReglagesFiscauxRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

/** Les depenses payees hors du tiroir-caisse. Celles du tiroir sont deja notees dans la caisse. */
@Service
public class Depenses {

    private static final BigDecimal CENT = new BigDecimal("100");

    private final OptionFiscale option;
    private final Fiscalite fiscalite;
    private final DepenseRepository depenses;
    private final ReglagesFiscauxRepository reglages;
    private final Calendrier calendrier;

    public Depenses(OptionFiscale option, Fiscalite fiscalite, DepenseRepository depenses,
                    ReglagesFiscauxRepository reglages, Calendrier calendrier) {
        this.option = option;
        this.fiscalite = fiscalite;
        this.depenses = depenses;
        this.reglages = reglages;
        this.calendrier = calendrier;
    }

    @Transactional(readOnly = true)
    public List<DepenseDto> lister(LocalDate debut, LocalDate fin) {
        Long commerce = option.exiger().getId();
        ReglagesFiscaux r = reglages.findByIdEntreprise(commerce).orElse(null);
        return depenses.findAllByIdEntrepriseAndJourBetweenOrderByJourDescIdDesc(commerce, debut, fin).stream()
                .map(d -> decrire(d, r)).toList();
    }

    @Transactional
    public DepenseDto enregistrer(Long id, DepenseDto saisie) {
        Entreprise e = option.exiger();
        Depense d = id == null ? new Depense() : modifiable(id, e.getId());
        verifier(saisie);
        ReglagesFiscaux r = reglages.findByIdEntreprise(e.getId()).orElse(null);
        d.setIdEntreprise(e.getId());
        d.setJour(saisie.jour());
        d.setCategorie(saisie.categorie());
        d.setLibelle(StringUtils.hasText(saisie.libelle()) ? couper(saisie.libelle(), 200) : saisie.categorie().libelle());
        d.setFournisseur(couper(saisie.fournisseur(), 150));
        d.setNiuFournisseur(couper(saisie.niuFournisseur(), 30));
        d.setMontantTtc(CalculFiscal.franc(saisie.montantTtc()));
        d.setMontantTva(saisie.montantTva() == null ? BigDecimal.ZERO : CalculFiscal.franc(saisie.montantTva()));
        d.setMoyen(saisie.moyen());
        d.setReference(couper(saisie.reference(), 100));
        d.setFactureElectronique(saisie.factureElectronique());
        fiscalite.attribuerTva(d, r);
        return decrire(depenses.save(d), r);
    }

    @Transactional
    public void supprimer(Long id) {
        depenses.delete(modifiable(id, option.exiger().getId()));
    }

    private Depense modifiable(Long id, Long commerce) {
        Depense d = depenses.findByIdAndIdEntreprise(id, commerce)
                .orElseThrow(() -> new EntityNotFoundException("Cette dépense n'existe pas", ErrorCodes.DEPENSE_NOT_FOUND));
        if (fiscalite.tvaDeclaree(commerce, d)) {
            throw refus("La TVA de cette dépense est déjà déclarée. L'administrateur doit d'abord retirer la déclaration de TVA de ce mois");
        }
        return d;
    }

    private void verifier(DepenseDto d) {
        LocalDate aujourdhui = calendrier.aujourdhui();
        if (d.jour() == null || d.categorie() == null || d.montantTtc() == null || d.moyen() == null) {
            throw refus("Indiquez le jour, la nature de la dépense, le montant et le moyen de paiement");
        }
        // La TVA d'une facture se recupere jusqu'a la fin de la deuxieme annee qui suit (article 143).
        if (d.jour().isAfter(aujourdhui) || d.jour().getYear() < aujourdhui.getYear() - 2) {
            throw refus("Le jour de la dépense va du 1er janvier d'il y a deux ans à aujourd'hui");
        }
        if (d.moyen() == ModeReglement.BON_ACHAT) {
            throw refus("Un bon d'achat ne paie pas une dépense");
        }
        BigDecimal ttc = CalculFiscal.franc(d.montantTtc());
        if (ttc.signum() <= 0 || ttc.precision() > 15) {
            throw refus("Le montant doit être supérieur à zéro");
        }
        BigDecimal tva = d.montantTva() == null ? BigDecimal.ZERO : CalculFiscal.franc(d.montantTva());
        // Un franc par ligne d'arrondi, large : la facture du fournisseur fait foi, pas notre calcul.
        BigDecimal maximum = ttc.multiply(CalculFiscal.TAUX_NORMAL).divide(CENT.add(CalculFiscal.TAUX_NORMAL), 0, RoundingMode.HALF_UP)
                .add(BigDecimal.TEN);
        if (tva.signum() < 0 || tva.compareTo(maximum) > 0 || tva.compareTo(ttc) >= 0) {
            throw refus("La TVA indiquée est trop forte : au taux de 19,25 %, elle ne dépasse pas " + maximum.subtract(BigDecimal.TEN) + " F sur ce montant");
        }
    }

    static DepenseDto decrire(Depense d, ReglagesFiscaux r) {
        String refus = r == null ? null : CalculFiscal.refusDeduction(r.getRegime(), d);
        if (refus == null && r != null && d.getMontantTva().signum() > 0 && d.getTvaDeductible().signum() == 0) {
            refus = "Dépense d'avant le premier mois suivi ici";
        }
        return new DepenseDto(d.getId(), d.getJour(), d.getCategorie(), d.getLibelle(), d.getFournisseur(), d.getNiuFournisseur(),
                d.getMontantTtc(), d.getMontantTva(), d.getMoyen(), d.getReference(), d.isFactureElectronique(), d.getTvaDeductible(),
                d.getMoisTva(), refus);
    }

    private static String couper(String texte, int longueur) {
        String net = StringUtils.hasText(texte) ? texte.trim() : null;
        return net == null || net.length() <= longueur ? net : net.substring(0, longueur);
    }

    private static InvalidEntityException refus(String message) {
        return new InvalidEntityException(message, ErrorCodes.DEPENSE_NOT_VALID);
    }
}
