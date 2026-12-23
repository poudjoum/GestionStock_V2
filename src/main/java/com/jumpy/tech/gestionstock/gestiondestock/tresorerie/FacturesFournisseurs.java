package com.jumpy.tech.gestionstock.gestiondestock.tresorerie;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionsDeCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.entities.CommandeFour;
import com.jumpy.tech.gestionstock.gestiondestock.entities.EtatCommande;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Fournisseur;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement;
import com.jumpy.tech.gestionstock.gestiondestock.exception.EntityNotFoundException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.ErrorCodes;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.CalculFiscal;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.CategorieDepense;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.CentreImpots;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.Depenses;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.ReglagesFiscaux;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.RegimeFiscal;
import com.jumpy.tech.gestionstock.gestiondestock.promotion.Calendrier;
import com.jumpy.tech.gestionstock.gestiondestock.repository.CompteTresorerieRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.FactureFournisseurRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.FournisseurRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.OperationCompteRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.ReglagesFiscauxRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.ReglementFournisseurRepository;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.AFacturerDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.EtatFactureFournisseur;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.FactureFournisseurDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.FacturesDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.ReglementFournisseurDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.RepriseDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.RetenueAReverserDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.ReversementDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Ce que le commerce doit a ses fournisseurs, et ce qu'il leur a paye.
 *
 * Les regles viennent du Code general des impots 2026 : especes (articles 8 bis et 143), retenues sur les
 * loyers et les honoraires (87, 88, 92 bis), precompte sur achats (21), TVA des services (134).
 */
@Service
public class FacturesFournisseurs {

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    /** La TVA d'un bien se recupere a sa livraison ; celle d'un service, quand il est paye. */
    private static final Set<CategorieDepense> BIENS = EnumSet.of(CategorieDepense.MARCHANDISES, CategorieDepense.MATERIEL,
            CategorieDepense.FOURNITURES, CategorieDepense.ELECTRICITE_EAU);

    private final FactureFournisseurRepository factures;
    private final ReglementFournisseurRepository reglements;
    private final FournisseurRepository fournisseurs;
    private final CompteTresorerieRepository comptesRepository;
    private final OperationCompteRepository operations;
    private final ReglagesFiscauxRepository reglages;
    private final Comptes comptes;
    private final Depenses depenses;
    private final SessionsDeCaisse caisses;
    private final EntityManager em;
    private final Calendrier calendrier;

    public FacturesFournisseurs(FactureFournisseurRepository factures, ReglementFournisseurRepository reglements,
                                FournisseurRepository fournisseurs, CompteTresorerieRepository comptesRepository,
                                OperationCompteRepository operations, ReglagesFiscauxRepository reglages, Comptes comptes,
                                Depenses depenses, SessionsDeCaisse caisses, EntityManager em, Calendrier calendrier) {
        this.factures = factures;
        this.reglements = reglements;
        this.fournisseurs = fournisseurs;
        this.comptesRepository = comptesRepository;
        this.operations = operations;
        this.reglages = reglages;
        this.comptes = comptes;
        this.depenses = depenses;
        this.caisses = caisses;
        this.em = em;
        this.calendrier = calendrier;
    }

    // --- Lire ---------------------------------------------------------------------------------

    /** Ce qui reste a payer ; avec `payees`, tout. */
    @Transactional(readOnly = true)
    public FacturesDto lister(boolean payees) {
        Long commerce = comptes.commerce();
        LocalDate aujourdhui = calendrier.aujourdhui();
        List<FactureFournisseur> toutes = factures.findAllByIdEntrepriseOrderByJourDescIdDesc(commerce);
        Map<Long, List<ReglementFournisseur>> paiements = reglements.findAllByIdEntrepriseOrderByJourAscIdAsc(commerce).stream()
                .collect(Collectors.groupingBy(ReglementFournisseur::getIdFacture));
        ReglagesFiscaux r = reglages.findByIdEntreprise(commerce).orElse(null);
        Noms noms = noms(commerce);
        List<FactureFournisseurDto> liste = toutes.stream()
                .map(f -> decrire(f, paiements.getOrDefault(f.getId(), List.of()), r, noms)).toList();
        List<AFacturerDto> recues = aFacturer(commerce, null);
        BigDecimal du = liste.stream().map(FactureFournisseurDto::reste).reduce(ZERO, BigDecimal::add);
        BigDecimal retard = liste.stream().filter(f -> f.etat() == EtatFactureFournisseur.EN_RETARD)
                .map(FactureFournisseurDto::reste).reduce(ZERO, BigDecimal::add);
        BigDecimal precompte = toutes.stream().filter(f -> f.getJour().getYear() == aujourdhui.getYear())
                .map(FactureFournisseur::getPrecompte).reduce(ZERO, BigDecimal::add);
        return new FacturesDto(payees ? liste : liste.stream().filter(f -> f.etat() != EtatFactureFournisseur.PAYEE).toList(),
                recues, du, retard, recues.stream().map(AFacturerDto::montant).reduce(ZERO, BigDecimal::add), precompte,
                retenues(commerce, toutes, paiements, aujourdhui), r == null ? null : r.getRegime(),
                r != null && r.getCentre() != CentreImpots.LOCAL);
    }

    @Transactional(readOnly = true)
    public FactureFournisseurDto lire(Long id) {
        FactureFournisseur f = factures.findAllByIdEntrepriseOrderByJourDescIdDesc(comptes.commerce()).stream()
                .filter(x -> x.getId().equals(id)).findFirst().orElseThrow(FacturesFournisseurs::inconnue);
        return decrire(f);
    }

    /** Ce qu'une facture pour cette commande couvrirait : le recu non facture, sinon ce qui est commande. */
    @Transactional(readOnly = true)
    public AFacturerDto proposer(Long idCommande) {
        return aCouvrir(commande(idCommande, LockModeType.NONE));
    }

    // --- Noter une facture --------------------------------------------------------------------

    @Transactional
    public FactureFournisseurDto enregistrer(Long id, FactureFournisseurDto d) {
        Long commerce = comptes.commerce();
        FactureFournisseur f = id == null ? new FactureFournisseur() : facture(id);
        if (id != null && f.isDejaPayee()) {
            throw refus("Cette facture a été payée avant le suivi. Supprimez-la pour la noter autrement");
        }
        if (id == null && d.idCommande() != null) {
            AFacturerDto couvert = aCouvrir(commande(d.idCommande(), LockModeType.PESSIMISTIC_WRITE));
            f.setIdCommande(couvert.idCommande());
            f.setValeurCouverte(couvert.montant());
            f.setIdFournisseur(couvert.idFournisseur());
        } else if (id == null || f.getIdCommande() == null) {
            if (d.idFournisseur() == null) {
                throw refus("Choisissez le fournisseur");
            }
            f.setIdFournisseur(fournisseurs.findById(d.idFournisseur()).filter(x -> commerce.equals(x.getIdEntreprise()))
                    .orElseThrow(() -> new EntityNotFoundException("Ce fournisseur n'existe pas", ErrorCodes.FOURNISSEUR_NOT_FOUND)).getId());
        }
        verifier(d);
        List<ReglementFournisseur> paiements = id == null ? List.of() : reglements.findAllByIdFactureOrderByJourAscIdAsc(id);
        BigDecimal ttc = CalculFiscal.franc(d.montantTtc());
        BigDecimal tva = franc(d.montantTva());
        BigDecimal precompte = franc(d.precompte());
        RetenueSource retenue = d.retenue() == null ? RetenueSource.AUCUNE : d.retenue();
        // Les impots et taxes sortent de la base : la retenue porte sur le prix du service.
        BigDecimal montantRetenue = retenue.sur(ttc.subtract(tva).subtract(precompte));
        if (!paiements.isEmpty() && (retenue != f.getRetenue() || montantRetenue.compareTo(f.getMontantRetenue()) != 0)) {
            throw refus("Un paiement est déjà noté : la retenue à la source ne change plus. Retirez d'abord le paiement");
        }
        if (ttc.subtract(montantRetenue).compareTo(somme(paiements)) < 0) {
            throw refus("Vous avez déjà payé " + somme(paiements) + " F : la facture ne peut pas être plus petite");
        }
        String numero = Comptes.couper(d.numero(), 60);
        if (numero != null && factures.existsByIdFournisseurAndNumeroIgnoreCaseAndIdNot(f.getIdFournisseur(), numero, id == null ? -1L : id)) {
            throw refus("La facture n° " + numero + " de ce fournisseur est déjà notée");
        }
        f.setIdEntreprise(commerce);
        f.setNumero(numero);
        f.setJour(d.jour());
        f.setEcheance(d.echeance());
        f.setCategorie(d.categorie());
        String libelle = Comptes.couper(d.libelle(), 200);
        f.setLibelle(libelle == null ? d.categorie().libelle() : libelle);
        f.setMontantTtc(ttc);
        f.setMontantTva(tva);
        f.setPrecompte(precompte);
        f.setNiuFournisseur(Comptes.couper(d.niuFournisseur(), 30));
        f.setFactureElectronique(d.factureElectronique());
        f.setRetenue(retenue);
        f.setMontantRetenue(montantRetenue);
        f = factures.saveAndFlush(f);
        suivre(f, paiements);
        return decrire(f);
    }

    private void verifier(FactureFournisseurDto d) {
        LocalDate aujourdhui = calendrier.aujourdhui();
        if (d.jour() == null || d.categorie() == null || d.montantTtc() == null) {
            throw refus("Indiquez le jour de la facture, sa nature et son montant");
        }
        if (d.jour().isAfter(aujourdhui) || d.jour().isBefore(aujourdhui.minusYears(5))) {
            throw refus("Le jour de la facture va d'il y a cinq ans à aujourd'hui");
        }
        if (d.echeance() != null && d.echeance().isBefore(d.jour())) {
            throw refus("La date limite de paiement ne peut pas précéder la facture");
        }
        BigDecimal ttc = CalculFiscal.franc(d.montantTtc());
        if (ttc.signum() <= 0 || ttc.precision() > 15) {
            throw refus("Le montant doit être supérieur à zéro");
        }
        BigDecimal precompte = franc(d.precompte());
        if (precompte.signum() < 0 || precompte.compareTo(ttc) >= 0) {
            throw refus("Le précompte doit être plus petit que le total de la facture");
        }
        Depenses.verifierTva(ttc.subtract(precompte), franc(d.montantTva()));
    }

    @Transactional
    public void supprimer(Long id) {
        FactureFournisseur f = facture(id);
        if (!reglements.findAllByIdFactureOrderByJourAscIdAsc(id).isEmpty()) {
            throw refus("Cette facture porte des paiements : retirez-les d'abord");
        }
        depenses.oublier(f);
        factures.delete(f);
    }

    /** Les commandes recues avant que les factures ne se notent ici : deja payees, ou encore dues. */
    @Transactional
    public FacturesDto reprendre(RepriseDto d) {
        if (d.commandes() == null || d.commandes().isEmpty()) {
            throw refus("Choisissez au moins une commande");
        }
        LocalDate aujourdhui = calendrier.aujourdhui();
        for (Long idCommande : d.commandes().stream().distinct().sorted().toList()) {
            AFacturerDto couvert = aCouvrir(commande(idCommande, LockModeType.PESSIMISTIC_WRITE));
            FactureFournisseur f = new FactureFournisseur();
            f.setIdEntreprise(comptes.commerce());
            f.setIdFournisseur(couvert.idFournisseur());
            f.setIdCommande(idCommande);
            f.setValeurCouverte(couvert.montant());
            f.setJour(couvert.jour().isAfter(aujourdhui) ? aujourdhui : couvert.jour());
            f.setCategorie(CategorieDepense.MARCHANDISES);
            f.setLibelle("Commande " + couvert.code());
            f.setMontantTtc(couvert.montant());
            f.setDejaPayee(d.dejaPayees());
            f = factures.saveAndFlush(f);
            if (!d.dejaPayees()) {
                suivre(f, List.of());
            }
        }
        return lister(false);
    }

    // --- Payer ----------------------------------------------------------------------------------

    @Transactional
    public FactureFournisseurDto payer(Long id, ReglementFournisseurDto d) {
        FactureFournisseur f = facture(id);
        if (d.idCompte() == null || d.jour() == null || d.montant() == null) {
            throw refus("Indiquez le compte, le jour et le montant payé");
        }
        CompteTresorerie c = comptes.ouvert(d.idCompte());
        ModeReglement moyen = d.moyen() == null ? c.getType().moyens().get(0) : d.moyen();
        if (!c.getType().moyens().contains(moyen)) {
            throw refus("On ne paie pas ainsi depuis le compte « " + c.getNom() + " »");
        }
        LocalDate aujourdhui = calendrier.aujourdhui();
        if (d.jour().isAfter(aujourdhui) || d.jour().isBefore(aujourdhui.minusYears(5))) {
            throw refus("Le jour du paiement va d'il y a cinq ans à aujourd'hui");
        }
        List<ReglementFournisseur> paiements = new ArrayList<>(reglements.findAllByIdFactureOrderByJourAscIdAsc(id));
        BigDecimal montant = CalculFiscal.franc(d.montant());
        BigDecimal reste = f.isDejaPayee() ? ZERO : f.netAPayer().subtract(somme(paiements));
        if (montant.signum() <= 0) {
            throw refus("Le montant doit être supérieur à zéro");
        }
        if (montant.compareTo(reste) > 0) {
            throw refus(reste.signum() == 0 ? "Cette facture est déjà payée" : "Il ne reste que " + reste + " F à payer sur cette facture");
        }
        ReglagesFiscaux r = reglages.findByIdEntreprise(f.getIdEntreprise()).orElse(null);
        // Payer en plusieurs fois n'y change rien : la loi regarde l'operation, donc la facture.
        if (moyen == ModeReglement.ESPECES && !d.confirme() && trop(f, r)) {
            throw refus("À partir de 100 000 F, une facture payée en espèces ne se déduit plus de l'impôt, et sa TVA est perdue "
                    + "(articles 8 bis et 143 du Code des impôts). Payez par banque ou Mobile Money, ou confirmez les espèces");
        }
        ReglementFournisseur p = new ReglementFournisseur();
        p.setIdEntreprise(f.getIdEntreprise());
        p.setIdFacture(id);
        p.setIdCompte(c.getId());
        p.setJour(d.jour());
        p.setMontant(montant);
        p.setMoyen(moyen);
        p.setReference(Comptes.couper(d.reference(), 100));
        p.setNotePar(comptes.qui());
        if (d.idSession() != null) {
            if (moyen != ModeReglement.ESPECES || !d.jour().equals(aujourdhui)) {
                throw refus("Seules des espèces payées aujourd'hui se prennent dans un tiroir ouvert");
            }
            String nom = nom(f.getIdFournisseur());
            p.setIdMouvementCaisse(caisses.sortirPourFournisseur(d.idSession(), montant,
                    "Fournisseur " + nom + " : " + reference(f), nom, f.getNumero()));
        }
        reglements.saveAndFlush(p);
        suivre(f, reglements.findAllByIdFactureOrderByJourAscIdAsc(id));
        return decrire(f);
    }

    @Transactional
    public FactureFournisseurDto retirerPaiement(Long id, Long idReglement) {
        FactureFournisseur f = facture(id);
        ReglementFournisseur p = reglements.findById(idReglement).filter(x -> x.getIdFacture().equals(id))
                .orElseThrow(() -> new EntityNotFoundException("Ce paiement n'existe pas", ErrorCodes.FACTURE_FOURNISSEUR_NOT_FOUND));
        reglements.delete(p);
        reglements.flush();
        if (p.getIdMouvementCaisse() != null) {
            caisses.rendreDuFournisseur(p.getIdMouvementCaisse());
        }
        suivre(f, reglements.findAllByIdFactureOrderByJourAscIdAsc(id));
        return decrire(f);
    }

    /** Verse aux impots ce qui a ete garde sur les paiements d'un mois. */
    @Transactional
    public FacturesDto reverser(ReversementDto d) {
        Long commerce = comptes.commerce();
        if (d.retenue() == null || d.mois() == null || d.idCompte() == null || d.jour() == null) {
            throw refus("Indiquez la retenue, le compte et le jour du versement");
        }
        CompteTresorerie c = comptes.ouvert(d.idCompte());
        em.lock(em.getReference(CompteTresorerie.class, c.getId()), LockModeType.PESSIMISTIC_WRITE);
        if (d.jour().isAfter(calendrier.aujourdhui()) || d.jour().isBefore(d.mois())) {
            throw refus("Le jour du versement va du mois des paiements à aujourd'hui");
        }
        RetenueAReverserDto du = lister(false).retenues().stream()
                .filter(x -> x.retenue() == d.retenue() && x.mois().equals(d.mois())).findFirst()
                .orElseThrow(() -> refus("Il n'y a plus rien à verser pour ce mois"));
        OperationCompte o = new OperationCompte();
        o.setIdEntreprise(commerce);
        o.setType(TypeOperation.ETAT);
        o.setJour(d.jour());
        o.setIdCompte(c.getId());
        o.setMontant(du.reste());
        o.setMotif(d.retenue().libelle() + " versée aux impôts");
        o.setReference(Comptes.couper(d.reference(), 100));
        o.setNotePar(comptes.qui());
        o.setRetenue(d.retenue());
        o.setMoisRetenue(d.mois());
        operations.saveAndFlush(o);
        return lister(false);
    }

    // --- Les regles ---------------------------------------------------------------------------

    /** A l'impot unique (IGS), ni la charge ni la TVA ne se deduisent : les especes n'y perdent rien. */
    private static boolean trop(FactureFournisseur f, ReglagesFiscaux r) {
        return (r == null || r.getRegime() == RegimeFiscal.REEL) && f.getMontantTtc().compareTo(CalculFiscal.ESPECES_MAX) >= 0;
    }

    private static List<String> alertes(FactureFournisseur f, List<ReglementFournisseur> paiements, boolean payee, ReglagesFiscaux r) {
        List<String> alertes = new ArrayList<>();
        if (f.isDejaPayee()) {
            return alertes;
        }
        if (trop(f, r) && paiements.stream().anyMatch(p -> p.getMoyen() == ModeReglement.ESPECES)) {
            alertes.add("Payée en espèces à partir de 100 000 F : ni la dépense ni la TVA ne se déduisent de l'impôt");
        }
        if (r != null && r.getRegime() == RegimeFiscal.REEL) {
            if (!f.isFactureElectronique() || f.getNiuFournisseur() == null) {
                alertes.add("Demandez une facture électronique avec le NIU du fournisseur : sans elle, la dépense et la TVA ne se déduisent pas");
            }
            if (f.getMontantTva().signum() > 0 && !BIENS.contains(f.getCategorie()) && !payee) {
                alertes.add("La TVA d'un service se récupère quand la facture est entièrement payée");
            }
        }
        if (f.getCategorie() == CategorieDepense.LOYER && f.getRetenue() == RetenueSource.AUCUNE) {
            alertes.add(r != null && r.getRegime() == RegimeFiscal.IGS
                    ? "Loyer sans retenue : c'est permis seulement si votre bailleur est au régime réel"
                    : "Loyer sans retenue : la loi demande d'en garder 10 % et de les verser aux impôts, sauf bailleur dispensé");
        }
        if (f.getCategorie() == CategorieDepense.HONORAIRES && f.getRetenue() == RetenueSource.AUCUNE && r != null && r.getCentre() != CentreImpots.LOCAL) {
            alertes.add("Honoraires sans retenue : votre centre des impôts demande d'en garder 5,5 %");
        }
        return alertes;
    }

    private void suivre(FactureFournisseur f, List<ReglementFournisseur> paiements) {
        boolean payee = somme(paiements).compareTo(f.netAPayer()) >= 0;
        ModeReglement moyen = paiements.stream().map(ReglementFournisseur::getMoyen).filter(m -> m == ModeReglement.ESPECES).findFirst()
                .orElse(paiements.isEmpty() ? null : paiements.get(paiements.size() - 1).getMoyen());
        LocalDate jourTva = BIENS.contains(f.getCategorie()) ? f.getJour() : payee ? paiements.get(paiements.size() - 1).getJour() : null;
        depenses.suivre(f, nom(f.getIdFournisseur()), moyen, jourTva);
    }

    /** Chaque paiement porte sa part de la retenue ; elle se verse avant le 15 du mois suivant (article 88). */
    private List<RetenueAReverserDto> retenues(Long commerce, List<FactureFournisseur> toutes,
                                               Map<Long, List<ReglementFournisseur>> paiements, LocalDate aujourdhui) {
        record Cle(LocalDate mois, RetenueSource retenue) {
        }
        Map<Cle, BigDecimal> dues = new TreeMap<>(Comparator.comparing(Cle::mois).thenComparing(Cle::retenue));
        for (FactureFournisseur f : toutes) {
            if (f.isDejaPayee() || f.getMontantRetenue().signum() == 0) {
                continue;
            }
            BigDecimal paye = ZERO;
            BigDecimal retenu = ZERO;
            for (ReglementFournisseur p : paiements.getOrDefault(f.getId(), List.of())) {
                paye = paye.add(p.getMontant());
                BigDecimal cumul = f.getMontantRetenue().multiply(paye).divide(f.netAPayer(), 0, RoundingMode.HALF_UP);
                dues.merge(new Cle(p.getJour().withDayOfMonth(1), f.getRetenue()), cumul.subtract(retenu), BigDecimal::add);
                retenu = cumul;
            }
        }
        Map<Cle, BigDecimal> versees = operations.findAllByIdEntrepriseAndRetenueIsNotNull(commerce).stream()
                .collect(Collectors.toMap(o -> new Cle(o.getMoisRetenue(), o.getRetenue()), OperationCompte::getMontant, BigDecimal::add));
        return dues.entrySet().stream().map(e -> {
            BigDecimal verse = versees.getOrDefault(e.getKey(), ZERO);
            LocalDate echeance = e.getKey().mois().plusMonths(1).withDayOfMonth(15);
            return new RetenueAReverserDto(e.getKey().retenue(), e.getKey().mois(), echeance, e.getValue(), verse,
                    e.getValue().subtract(verse), aujourdhui.isAfter(echeance));
        }).filter(x -> x.reste().signum() > 0).toList();
    }

    // --- Les commandes --------------------------------------------------------------------------

    private CommandeFour commande(Long id, LockModeType verrou) {
        CommandeFour c = em.find(CommandeFour.class, id, verrou);
        if (c == null || !comptes.commerce().equals(c.getIdEntreprise())) {
            throw new EntityNotFoundException("Cette commande n'existe pas", ErrorCodes.COMMANDE_FOURNISSEUR_NOT_FOUND);
        }
        return c;
    }

    private AFacturerDto aCouvrir(CommandeFour c) {
        if (c.getEtat() == EtatCommande.EN_PREPARATION || c.getEtat() == EtatCommande.ANNULEE) {
            throw refus("Cette commande n'a pas été passée au fournisseur : elle n'a pas de facture");
        }
        em.flush();
        return aFacturer(c.getIdEntreprise(), c.getId()).stream().findFirst()
                .orElseThrow(() -> refus("La commande " + c.getCode() + " est déjà entièrement facturée"));
    }

    /**
     * Le recu qu'aucune facture ne couvre. Pour une commande precise, a defaut, ce qui est commande et
     * pas encore facture : certains fournisseurs se font payer avant de livrer.
     */
    @SuppressWarnings("unchecked")
    private List<AFacturerDto> aFacturer(Long commerce, Long idCommande) {
        List<Object[]> lignes = em.createNativeQuery("""
                        select c.id, c.code, x.id, concat_ws(' ', x.prenom, x.nom),
                               cast(coalesce(c.date_commande, c.creation_date) at time zone :zone as date) as jour, c.etat,
                               coalesce(sum(l.quantite_livree * l.prix_unitaire), 0) as recu, coalesce(sum(l.quantite * l.prix_unitaire), 0) as commande,
                               coalesce((select sum(f.valeur_couverte) from facture_fournisseur f where f.id_commande = c.id), 0) as couvert
                        from commande_fournisseur c join fournisseur x on x.id = c.id_fournisseur
                        join ligne_cmnde_fournisseur l on l.id_commande_fournisseur = c.id
                        where c.id_entreprise = :entreprise and c.etat in ('VALIDEE', 'PARTIELLEMENT_LIVREE', 'LIVREE', 'CLOTUREE')
                          and (cast(:commande as bigint) is null or c.id = :commande)
                        group by c.id, c.code, x.id, x.prenom, x.nom, c.date_commande, c.creation_date, c.etat order by jour desc, c.id desc
                        """)
                .setParameter("zone", calendrier.fuseau().getId())
                .setParameter("entreprise", commerce).setParameter("commande", idCommande).getResultList();
        List<AFacturerDto> liste = new ArrayList<>();
        for (Object[] l : lignes) {
            EtatCommande etat = EtatCommande.valueOf((String) l[5]);
            BigDecimal couvert = (BigDecimal) l[8];
            BigDecimal reste = CalculFiscal.franc(((BigDecimal) l[6]).subtract(couvert));
            if (reste.signum() <= 0 && idCommande != null && !etat.estTerminal()) {
                reste = CalculFiscal.franc(((BigDecimal) l[7]).subtract(couvert));
            }
            if (reste.signum() > 0) {
                liste.add(new AFacturerDto(((Number) l[0]).longValue(), (String) l[1], ((Number) l[2]).longValue(), (String) l[3],
                        Mouvements.jour(l[4]), etat, reste));
            }
        }
        return liste;
    }

    // --- Les outils ---------------------------------------------------------------------------

    private record Noms(Map<Long, String> fournisseurs, Map<Long, String> comptes, Map<Long, String> commandes) {
    }

    private Noms noms(Long commerce) {
        Map<Long, String> codes = em.createQuery("select c.id, c.code from CommandeFour c where c.idEntreprise = :e", Object[].class)
                .setParameter("e", commerce).getResultList().stream().collect(Collectors.toMap(l -> (Long) l[0], l -> l[1] == null ? "" : (String) l[1]));
        return new Noms(fournisseurs.findAllByIdEntreprise(commerce).stream().collect(Collectors.toMap(Fournisseur::getId, FacturesFournisseurs::nom)),
                comptesRepository.findAllByIdEntrepriseOrderById(commerce).stream()
                        .collect(Collectors.toMap(CompteTresorerie::getId, CompteTresorerie::getNom)), codes);
    }

    private FactureFournisseurDto decrire(FactureFournisseur f) {
        return decrire(f, reglements.findAllByIdFactureOrderByJourAscIdAsc(f.getId()),
                reglages.findByIdEntreprise(f.getIdEntreprise()).orElse(null), noms(f.getIdEntreprise()));
    }

    private FactureFournisseurDto decrire(FactureFournisseur f, List<ReglementFournisseur> paiements, ReglagesFiscaux r, Noms noms) {
        BigDecimal net = f.netAPayer();
        BigDecimal paye = f.isDejaPayee() ? net : somme(paiements);
        BigDecimal reste = net.subtract(paye);
        EtatFactureFournisseur etat = reste.signum() <= 0 ? EtatFactureFournisseur.PAYEE
                : f.getEcheance() != null && f.getEcheance().isBefore(calendrier.aujourdhui()) ? EtatFactureFournisseur.EN_RETARD
                : paye.signum() > 0 ? EtatFactureFournisseur.PARTIELLE : EtatFactureFournisseur.A_PAYER;
        return new FactureFournisseurDto(f.getId(), f.getIdFournisseur(), noms.fournisseurs().get(f.getIdFournisseur()), f.getIdCommande(),
                f.getIdCommande() == null ? null : noms.commandes().get(f.getIdCommande()), f.getNumero(), f.getJour(), f.getEcheance(),
                f.getCategorie(), f.getLibelle(), f.getMontantTtc(), f.getMontantTva(), f.getPrecompte(), f.getNiuFournisseur(),
                f.isFactureElectronique(), f.getRetenue(), f.getMontantRetenue(), net,
                alertes(f, paiements, etat == EtatFactureFournisseur.PAYEE, r), f.isDejaPayee(), paye, reste, etat,
                paiements.stream().map(p -> new ReglementFournisseurDto(p.getId(), p.getIdCompte(), noms.comptes().get(p.getIdCompte()),
                        p.getJour(), p.getMontant(), p.getMoyen(), p.getReference(), null, false, p.getIdMouvementCaisse() != null)).toList());
    }

    private FactureFournisseur facture(Long id) {
        return factures.findByIdAndIdEntreprise(id, comptes.commerce()).orElseThrow(FacturesFournisseurs::inconnue);
    }

    private String nom(Long idFournisseur) {
        return fournisseurs.findById(idFournisseur).map(FacturesFournisseurs::nom).orElse("");
    }

    private static String nom(Fournisseur f) {
        return ((f.getPrenom() == null ? "" : f.getPrenom() + " ") + (f.getNom() == null ? "" : f.getNom())).trim();
    }

    private static String reference(FactureFournisseur f) {
        return f.getNumero() == null ? f.getLibelle() : "facture " + f.getNumero();
    }

    private static BigDecimal somme(List<ReglementFournisseur> paiements) {
        return paiements.stream().map(ReglementFournisseur::getMontant).reduce(ZERO, BigDecimal::add);
    }

    private static BigDecimal franc(BigDecimal m) {
        return m == null ? ZERO : CalculFiscal.franc(m);
    }

    private static EntityNotFoundException inconnue() {
        return new EntityNotFoundException("Cette facture n'existe pas", ErrorCodes.FACTURE_FOURNISSEUR_NOT_FOUND);
    }

    private static InvalidEntityException refus(String message) {
        return new InvalidEntityException(message, ErrorCodes.FACTURE_FOURNISSEUR_NOT_VALID);
    }
}
