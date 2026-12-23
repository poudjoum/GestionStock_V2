package com.jumpy.tech.gestionstock.gestiondestock.fiscal;

import com.jumpy.tech.gestionstock.gestiondestock.entities.Entreprise;
import com.jumpy.tech.gestionstock.gestiondestock.exception.ErrorCodes;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.ReglagesFiscauxDto;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.VentesConnuesDto;
import com.jumpy.tech.gestionstock.gestiondestock.promotion.Calendrier;
import com.jumpy.tech.gestionstock.gestiondestock.repository.DeclarationFiscaleRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.DepenseRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.ReglagesFiscauxRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

/** Le regime du commerce, et le mois ou l'outil prend la suite de ce qui se faisait a la main. */
@Service
public class Fiscalite {

    private final OptionFiscale option;
    private final ReglagesFiscauxRepository reglages;
    private final DepenseRepository depenses;
    private final DeclarationFiscaleRepository declarations;
    private final LecteurChiffres lecteur;
    private final Calendrier calendrier;

    public Fiscalite(OptionFiscale option, ReglagesFiscauxRepository reglages, DepenseRepository depenses,
                     DeclarationFiscaleRepository declarations, LecteurChiffres lecteur, Calendrier calendrier) {
        this.option = option;
        this.reglages = reglages;
        this.depenses = depenses;
        this.declarations = declarations;
        this.lecteur = lecteur;
        this.calendrier = calendrier;
    }

    @Transactional(readOnly = true)
    public ReglagesFiscauxDto lire() {
        Entreprise e = option.exiger();
        return reglages.findByIdEntreprise(e.getId()).map(Fiscalite::decrire).orElseGet(() -> {
            LocalDate depuis = calendrier.aujourdhui().withDayOfMonth(1);
            VentesConnuesDto connues = ventesConnues(depuis);
            // Un commerce qui facture deja la TVA est au reel ; les autres, presque toujours, a l'IGS.
            return new ReglagesFiscauxDto(false, e.isAssujettieTva() ? RegimeFiscal.REEL : RegimeFiscal.IGS, ActiviteFiscale.COMMERCE,
                    CentreImpots.LOCAL, false, false, false, false, depuis, BigDecimal.ZERO, connues.avant(), connues.anneePrecedente());
        });
    }

    @Transactional(readOnly = true)
    public VentesConnuesDto ventesConnues(LocalDate depuis) {
        Entreprise e = option.exiger();
        YearMonth premier = YearMonth.from(depuis);
        YearMonth janvier = premier.withMonth(1);
        BigDecimal avant = BigDecimal.ZERO;
        BigDecimal precedente = BigDecimal.ZERO;
        for (var m : lecteur.lire(e.getId(), janvier.minusYears(1), premier).entrySet()) {
            if (m.getKey().isBefore(janvier)) {
                precedente = precedente.add(m.getValue().ventes);
            } else if (m.getKey().isBefore(premier)) {
                avant = avant.add(m.getValue().ventes);
            }
        }
        return new VentesConnuesDto(avant, precedente.signum() == 0 ? null : precedente);
    }

    @Transactional
    public ReglagesFiscauxDto regler(ReglagesFiscauxDto d) {
        Entreprise e = option.exiger();
        if (d.regime() == null || d.activite() == null || d.centre() == null || d.depuis() == null) {
            throw refus("Choisissez le régime, l'activité, le centre des impôts et le premier mois à suivre");
        }
        LocalDate depuis = d.depuis().withDayOfMonth(1);
        LocalDate aujourdhui = calendrier.aujourdhui();
        if (depuis.isAfter(aujourdhui) || depuis.isBefore(aujourdhui.minusYears(5))) {
            throw refus("Le premier mois à suivre va d'il y a cinq ans au mois en cours");
        }
        if (negatif(d.creditTva()) || negatif(d.ventesAvant()) || negatif(d.ventesAnneePrecedente())) {
            throw refus("Un montant ne peut pas être négatif");
        }
        ReglagesFiscaux r = reglages.findByIdEntreprise(e.getId()).orElseGet(ReglagesFiscaux::new);
        BigDecimal credit = d.regime() == RegimeFiscal.REEL ? montant(d.creditTva()) : BigDecimal.ZERO;
        boolean tvaNotee = declarations.findAllByIdEntrepriseOrderByDebut(e.getId()).stream()
                .anyMatch(x -> x.getType() == TypeDeclaration.TVA && !x.getDebut().isBefore(depuis));
        if (tvaNotee && r.getId() != null && r.getRegime() == d.regime()
                && (!depuis.equals(r.getDepuis()) || credit.compareTo(r.getCreditTva()) != 0)) {
            throw refus("Une TVA est déjà notée faite : le premier mois et le crédit de départ ne changent plus. "
                    + "Retirez d'abord cette déclaration");
        }
        r.setIdEntreprise(e.getId());
        r.setRegime(d.regime());
        r.setActivite(d.activite());
        r.setCentre(d.centre());
        r.setSociete(d.societe());
        r.setAdherentCga(d.adherentCga());
        r.setIgsTrimestriel(d.igsTrimestriel());
        r.setSalairesMensuels(d.salairesMensuels());
        r.setDepuis(depuis);
        r.setCreditTva(credit);
        r.setVentesAvant(depuis.getMonthValue() == 1 ? BigDecimal.ZERO : montant(d.ventesAvant()));
        r.setVentesAnneePrecedente(d.ventesAnneePrecedente() == null ? null : montant(d.ventesAnneePrecedente()));
        reglages.save(r);
        // Le regime et le premier mois decident de la TVA qui se recupere ; ce qui est declare reste.
        for (Depense depense : depenses.findAllByIdEntreprise(e.getId())) {
            if (!tvaDeclaree(e.getId(), depense)) {
                attribuerTva(depense, r);
            }
        }
        return decrire(r);
    }

    /** Ce qui se deduit, et le premier mois encore ouvert pour le deduire. */
    void attribuerTva(Depense d, ReglagesFiscaux r) {
        // La TVA d'un service attend que la facture soit payee ; celle d'un bien, sa livraison.
        LocalDate exigible = d.getIdFactureFournisseur() == null ? d.getJour() : d.getJourTva();
        LocalDate mois = (exigible == null ? d.getJour() : exigible).withDayOfMonth(1);
        boolean deductible = r != null && exigible != null && !mois.isBefore(r.getDepuis()) && CalculFiscal.refusDeduction(r.getRegime(), d) == null;
        List<LocalDate> declares = !deductible ? List.of() : declarations.findAllByIdEntrepriseOrderByDebut(d.getIdEntreprise()).stream()
                .filter(x -> x.getType() == TypeDeclaration.TVA).map(DeclarationFiscale::getDebut).toList();
        while (declares.contains(mois)) {
            mois = mois.plusMonths(1);
        }
        d.setTvaDeductible(deductible ? d.getMontantTva() : BigDecimal.ZERO);
        d.setMoisTva(mois);
    }

    boolean tvaDeclaree(Long entreprise, Depense d) {
        return d.getTvaDeductible().signum() > 0 && declarations.findAllByIdEntrepriseOrderByDebut(entreprise).stream()
                .anyMatch(x -> x.getType() == TypeDeclaration.TVA && x.getDebut().equals(d.getMoisTva()));
    }

    /** Les ventes d'une annee, completees de ce qui precede l'outil ; nul quand on ne les connait pas. */
    static BigDecimal ventesAnnee(ReglagesFiscaux r, java.util.Map<YearMonth, ChiffresDuMois> mois, int annee) {
        int premiere = r.getDepuis().getYear();
        if (annee < premiere) {
            return annee == premiere - 1 ? r.getVentesAnneePrecedente() : null;
        }
        BigDecimal somme = annee == premiere ? r.getVentesAvant() : BigDecimal.ZERO;
        YearMonth depuis = YearMonth.from(r.getDepuis());
        for (var m : mois.entrySet()) {
            if (m.getKey().getYear() == annee && !m.getKey().isBefore(depuis)) {
                somme = somme.add(m.getValue().ventes);
            }
        }
        return somme;
    }

    private static ReglagesFiscauxDto decrire(ReglagesFiscaux r) {
        return new ReglagesFiscauxDto(true, r.getRegime(), r.getActivite(), r.getCentre(), r.isSociete(), r.isAdherentCga(),
                r.isIgsTrimestriel(), r.isSalairesMensuels(), r.getDepuis(), r.getCreditTva(), r.getVentesAvant(), r.getVentesAnneePrecedente());
    }

    private static boolean negatif(BigDecimal m) {
        return m != null && m.signum() < 0;
    }

    private static BigDecimal montant(BigDecimal m) {
        return m == null ? BigDecimal.ZERO : CalculFiscal.franc(m);
    }

    private static InvalidEntityException refus(String message) {
        return new InvalidEntityException(message, ErrorCodes.DECLARATION_NOT_VALID);
    }
}
