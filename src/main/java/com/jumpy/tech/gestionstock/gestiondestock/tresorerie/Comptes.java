package com.jumpy.tech.gestionstock.gestiondestock.tresorerie;

import com.jumpy.tech.gestionstock.gestiondestock.config.security.service.UserDetailsImpl;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement;
import com.jumpy.tech.gestionstock.gestiondestock.exception.EntityNotFoundException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.ErrorCodes;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.CalculFiscal;
import com.jumpy.tech.gestionstock.gestiondestock.promotion.Calendrier;
import com.jumpy.tech.gestionstock.gestiondestock.repository.AffectationMoyenRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.CompteTresorerieRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.OperationCompteRepository;
import com.jumpy.tech.gestionstock.gestiondestock.config.security.Cloisonnement;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.CompteDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.ComptesDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.LigneReleveDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.Nature;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.OperationDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.ReleveDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.SansCompteDto;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Les comptes du commerce, leur solde et leur releve. */
@Service
public class Comptes {

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private final CompteTresorerieRepository comptes;
    private final AffectationMoyenRepository affectations;
    private final OperationCompteRepository operations;
    private final Mouvements mouvements;
    private final Cloisonnement cloisonnement;
    private final Calendrier calendrier;

    public Comptes(CompteTresorerieRepository comptes, AffectationMoyenRepository affectations, OperationCompteRepository operations,
                   Mouvements mouvements, Cloisonnement cloisonnement, Calendrier calendrier) {
        this.comptes = comptes;
        this.affectations = affectations;
        this.operations = operations;
        this.mouvements = mouvements;
        this.cloisonnement = cloisonnement;
        this.calendrier = calendrier;
    }

    // --- Les soldes ---------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public ComptesDto lister() {
        Long commerce = commerce();
        LocalDate aujourdhui = calendrier.aujourdhui();
        List<CompteTresorerie> liste = comptes.findAllByIdEntrepriseOrderById(commerce);
        Map<ModeReglement, List<AffectationMoyen>> ou = affectations(commerce);
        Map<Long, BigDecimal> soldes = soldes(commerce, liste, ou, aujourdhui);

        List<SansCompteDto> sansCompte = new ArrayList<>();
        if (!liste.isEmpty()) {
            Map<ModeReglement, BigDecimal[]> perdus = new EnumMap<>(ModeReglement.class);
            for (Mouvements.Total t : mouvements.totaux(commerce, premierJour(liste), aujourdhui)) {
                if (t.compte() == null && nullePart(ou.get(t.moyen()), t.jour())) {
                    BigDecimal[] p = perdus.computeIfAbsent(t.moyen(), k -> new BigDecimal[]{ZERO, ZERO});
                    p[t.montant().signum() > 0 ? 0 : 1] = p[t.montant().signum() > 0 ? 0 : 1].add(t.montant().abs());
                }
            }
            perdus.forEach((m, p) -> sansCompte.add(new SansCompteDto(m, franc(p[0]), franc(p[1]))));
        }
        List<CompteDto> decrits = liste.stream().map(c -> decrire(c, ou, soldes.get(c.getId()))).toList();
        BigDecimal total = decrits.stream().filter(c -> !c.ferme()).map(CompteDto::solde).reduce(ZERO, BigDecimal::add);
        return new ComptesDto(decrits, total, sansCompte);
    }

    @Transactional(readOnly = true)
    public ReleveDto releve(Long id, LocalDate debut, LocalDate fin) {
        CompteTresorerie c = compte(id);
        if (debut == null || fin == null || fin.isBefore(debut)) {
            throw refus("Choisissez une période : un premier jour, puis un dernier");
        }
        Map<ModeReglement, List<AffectationMoyen>> ou = affectations(c.getIdEntreprise());
        LocalDate premier = debut.isBefore(c.getDepuis()) ? c.getDepuis() : debut;
        BigDecimal avant = soldes(c.getIdEntreprise(), List.of(c), ou, premier.minusDays(1)).get(id);
        BigDecimal solde = avant;
        BigDecimal entrees = ZERO;
        BigDecimal sorties = ZERO;
        List<LigneReleveDto> lignes = new ArrayList<>();
        Set<Long> versementsInternes = new HashSet<>();
        List<Mouvements.Mouvement> siens = fin.isBefore(premier) ? List.of()
                : mouvements.detail(c.getIdEntreprise(), premier, fin).stream()
                .filter(m -> id.equals(m.compte() != null ? m.compte() : compteDe(ou.get(m.moyen()), m.jour()))).toList();
        // Un cheque deja compte a la banque y est « verse » sans rien changer : deux lignes qui s'annulent.
        Map<Long, Long> versements = new HashMap<>();
        siens.stream().filter(m -> m.nature() == Nature.VERSEMENT).forEach(m -> versements.merge(m.source(), 1L, Long::sum));
        versements.forEach((source, n) -> {
            if (n > 1) {
                versementsInternes.add(source);
            }
        });
        for (Mouvements.Mouvement m : siens) {
            if (m.nature() == Nature.VERSEMENT && versementsInternes.contains(m.source())) {
                continue;
            }
            solde = solde.add(m.montant());
            if (m.montant().signum() > 0) {
                entrees = entrees.add(m.montant());
            } else {
                sorties = sorties.subtract(m.montant());
            }
            boolean operation = Arrays.stream(TypeOperation.values()).anyMatch(t -> t.name().equals(m.nature().name()));
            lignes.add(new LigneReleveDto(m.jour(), m.nature(), m.libelle(), franc(m.montant()), franc(solde), operation ? m.source() : null));
        }
        BigDecimal maintenant = soldes(c.getIdEntreprise(), List.of(c), ou, calendrier.aujourdhui()).get(id);
        return new ReleveDto(decrire(c, ou, maintenant), debut, fin, franc(avant), franc(entrees), franc(sorties), franc(solde), lignes);
    }

    private Map<Long, BigDecimal> soldes(Long commerce, List<CompteTresorerie> liste, Map<ModeReglement, List<AffectationMoyen>> ou, LocalDate au) {
        Map<Long, BigDecimal> soldes = new HashMap<>();
        Map<Long, LocalDate> depuis = new HashMap<>();
        for (CompteTresorerie c : liste) {
            soldes.put(c.getId(), c.getSoldeDepart());
            depuis.put(c.getId(), c.getDepuis());
        }
        if (liste.isEmpty() || au.isBefore(premierJour(liste))) {
            return soldes;
        }
        for (Mouvements.Total t : mouvements.totaux(commerce, premierJour(liste), au)) {
            Long compte = t.compte() != null ? t.compte() : compteDe(ou.get(t.moyen()), t.jour());
            // Ce qui precede le premier jour suivi est deja dans le solde de depart.
            if (compte != null && soldes.containsKey(compte) && !t.jour().isBefore(depuis.get(compte))) {
                soldes.merge(compte, t.montant(), BigDecimal::add);
            }
        }
        return soldes;
    }

    // --- Ouvrir, corriger, fermer ---------------------------------------------------------------

    @Transactional
    public CompteDto enregistrer(Long id, CompteDto d) {
        Long commerce = commerce();
        LocalDate aujourdhui = calendrier.aujourdhui();
        CompteTresorerie c = id == null ? new CompteTresorerie() : compte(id);
        String nom = StringUtils.hasText(d.nom()) ? couper(d.nom(), 80) : null;
        if (nom == null || d.type() == null || d.soldeDepart() == null || d.depuis() == null) {
            throw refus("Indiquez le nom du compte, son type, ce qu'il contient et depuis quel jour");
        }
        if (d.depuis().isAfter(aujourdhui) || d.depuis().isBefore(aujourdhui.minusYears(5))) {
            throw refus("Le premier jour suivi va d'il y a cinq ans à aujourd'hui");
        }
        if (d.soldeDepart().abs().compareTo(new BigDecimal("1000000000000")) > 0) {
            throw refus("Le solde de départ est trop grand");
        }
        if (comptes.findAllByIdEntrepriseOrderById(commerce).stream()
                .anyMatch(x -> !Objects.equals(x.getId(), id) && x.getNom().equalsIgnoreCase(nom))) {
            throw refus("Vous avez déjà un compte à ce nom");
        }
        LocalDate ancien = c.getDepuis();
        c.setIdEntreprise(commerce);
        c.setNom(nom);
        c.setType(d.type());
        c.setNumero(couper(d.numero(), 60));
        c.setSoldeDepart(CalculFiscal.franc(d.soldeDepart()));
        c.setDepuis(d.depuis());
        c = comptes.save(c);

        Map<ModeReglement, List<AffectationMoyen>> ou = affectations(commerce);
        if (ancien != null && !ancien.equals(d.depuis())) {
            // Les moyens attribues le premier jour suivent le compte quand ce jour se corrige.
            for (List<AffectationMoyen> suite : ou.values()) {
                AffectationMoyen premiere = suite.get(0);
                if (id.equals(premiere.getIdCompte()) && premiere.getDepuis().equals(ancien)
                        && (suite.size() == 1 || d.depuis().isBefore(suite.get(1).getDepuis()))) {
                    premiere.setDepuis(d.depuis());
                }
            }
        }
        List<ModeReglement> recoit = d.recoit() == null ? List.of() : d.recoit();
        for (ModeReglement moyen : ModeReglement.values()) {
            List<AffectationMoyen> suite = ou.getOrDefault(moyen, List.of());
            boolean ici = !suite.isEmpty() && c.getId().equals(fin(suite).getIdCompte());
            if (recoit.contains(moyen) && moyen != ModeReglement.BON_ACHAT && !ici) {
                attribuer(commerce, moyen, c.getId(), suite, suite.isEmpty() ? c.getDepuis() : aujourdhui);
            } else if (!recoit.contains(moyen) && ici) {
                attribuer(commerce, moyen, null, suite, aujourdhui);
            }
        }
        affectations.flush();
        ou = affectations(commerce);
        return decrire(c, ou, soldes(commerce, List.of(c), ou, aujourdhui).get(c.getId()));
    }

    private void attribuer(Long commerce, ModeReglement moyen, Long compte, List<AffectationMoyen> suite, LocalDate depuis) {
        // Deux changements le meme jour : le dernier compte.
        AffectationMoyen a = !suite.isEmpty() && !fin(suite).getDepuis().isBefore(depuis) ? fin(suite) : new AffectationMoyen();
        a.setIdEntreprise(commerce);
        a.setMoyen(moyen);
        a.setIdCompte(compte);
        if (a.getDepuis() == null) {
            a.setDepuis(depuis);
        }
        affectations.save(a);
    }

    @Transactional
    public void fermer(Long id, boolean ferme) {
        CompteTresorerie c = compte(id);
        if (ferme) {
            Map<ModeReglement, List<AffectationMoyen>> ou = affectations(c.getIdEntreprise());
            if (franc(soldes(c.getIdEntreprise(), List.of(c), ou, calendrier.aujourdhui()).get(id)).signum() != 0) {
                throw refus("Ce compte n'est pas à zéro. Transférez d'abord ce qu'il contient vers un autre compte");
            }
            if (!decrire(c, ou, ZERO).recoit().isEmpty()) {
                throw refus("Des paiements arrivent encore sur ce compte. Donnez-les d'abord à un autre compte");
            }
        }
        c.setFerme(ferme);
    }

    // --- Les operations -----------------------------------------------------------------------

    @Transactional
    public OperationDto noter(OperationDto d) {
        if (d.type() == null || d.jour() == null || d.idCompte() == null || d.montant() == null) {
            throw refus("Indiquez l'opération, le jour, le compte et le montant");
        }
        CompteTresorerie c = ouvert(d.idCompte());
        BigDecimal montant = CalculFiscal.franc(d.montant());
        if (montant.signum() == 0 || montant.precision() > 15 || montant.signum() < 0 && d.type() != TypeOperation.AJUSTEMENT) {
            throw refus("Le montant doit être supérieur à zéro");
        }
        if (d.type() == TypeOperation.AJUSTEMENT && !StringUtils.hasText(d.motif())) {
            throw refus("Dites pourquoi le solde est corrigé");
        }
        verifierJour(d.jour(), c);
        CompteTresorerie vers = null;
        if (d.type() == TypeOperation.TRANSFERT) {
            if (d.idCompteDestination() == null || d.idCompteDestination().equals(d.idCompte())) {
                throw refus("Choisissez le compte qui reçoit l'argent : un autre que celui de départ");
            }
            vers = ouvert(d.idCompteDestination());
            verifierJour(d.jour(), vers);
        }
        OperationCompte o = new OperationCompte();
        o.setIdEntreprise(c.getIdEntreprise());
        o.setType(d.type());
        o.setJour(d.jour());
        o.setIdCompte(c.getId());
        o.setIdCompteDestination(vers == null ? null : vers.getId());
        o.setMontant(montant);
        String motif = couper(d.motif(), 200);
        o.setMotif(motif == null && vers != null ? "De " + c.getNom() + " vers " + vers.getNom() : motif);
        o.setReference(couper(d.reference(), 100));
        o.setNotePar(qui());
        o = operations.save(o);
        return new OperationDto(o.getId(), o.getType(), o.getJour(), o.getIdCompte(), o.getIdCompteDestination(), o.getMontant(),
                o.getMotif(), o.getReference());
    }

    @Transactional
    public void retirer(Long idOperation) {
        operations.delete(operations.findByIdAndIdEntreprise(idOperation, commerce())
                .orElseThrow(() -> new EntityNotFoundException("Cette opération n'existe pas", ErrorCodes.COMPTE_NOT_FOUND)));
    }

    private void verifierJour(LocalDate jour, CompteTresorerie c) {
        if (jour.isAfter(calendrier.aujourdhui()) || jour.isBefore(c.getDepuis())) {
            throw refus("Le jour va du premier jour suivi de « " + c.getNom() + " » à aujourd'hui");
        }
    }

    // --- Pour les factures fournisseurs ---------------------------------------------------------

    Long commerce() {
        Long id = cloisonnement.entrepriseCourante();
        if (id == null) {
            throw new EntityNotFoundException("Ce compte n'est rattaché à aucun commerce", ErrorCodes.ENTREPRISE_NOT_FOUND);
        }
        return id;
    }

    CompteTresorerie ouvert(Long id) {
        CompteTresorerie c = compte(id);
        if (c.isFerme()) {
            throw refus("Le compte « " + c.getNom() + " » est fermé");
        }
        return c;
    }

    String qui() {
        return cloisonnement.estAuthentifie() && SecurityContextHolder.getContext().getAuthentication()
                .getPrincipal() instanceof UserDetailsImpl u ? u.getUsername() : null;
    }

    static String couper(String texte, int longueur) {
        String net = StringUtils.hasText(texte) ? texte.trim() : null;
        return net == null || net.length() <= longueur ? net : net.substring(0, longueur);
    }

    // --- Les outils ---------------------------------------------------------------------------

    private CompteTresorerie compte(Long id) {
        return comptes.findByIdAndIdEntreprise(id, commerce())
                .orElseThrow(() -> new EntityNotFoundException("Ce compte n'existe pas", ErrorCodes.COMPTE_NOT_FOUND));
    }

    private Map<ModeReglement, List<AffectationMoyen>> affectations(Long commerce) {
        Map<ModeReglement, List<AffectationMoyen>> ou = new EnumMap<>(ModeReglement.class);
        for (AffectationMoyen a : affectations.findAllByIdEntrepriseOrderByDepuis(commerce)) {
            ou.computeIfAbsent(a.getMoyen(), k -> new ArrayList<>()).add(a);
        }
        return ou;
    }

    private static Long compteDe(List<AffectationMoyen> suite, LocalDate jour) {
        AffectationMoyen a = derniere(suite, jour);
        return a == null ? null : a.getIdCompte();
    }

    /** Vrai si personne n'a dit ou tombe ce moyen. Avant la premiere affectation, le solde de depart le compte. */
    private static boolean nullePart(List<AffectationMoyen> suite, LocalDate jour) {
        AffectationMoyen a = derniere(suite, jour);
        return suite == null || a != null && a.getIdCompte() == null;
    }

    private static AffectationMoyen derniere(List<AffectationMoyen> suite, LocalDate jour) {
        return suite == null ? null : suite.stream().filter(a -> !a.getDepuis().isAfter(jour)).reduce((x, y) -> y).orElse(null);
    }

    private static AffectationMoyen fin(List<AffectationMoyen> suite) {
        return suite.get(suite.size() - 1);
    }

    private static LocalDate premierJour(List<CompteTresorerie> liste) {
        return liste.stream().map(CompteTresorerie::getDepuis).min(LocalDate::compareTo).orElseThrow();
    }

    private static CompteDto decrire(CompteTresorerie c, Map<ModeReglement, List<AffectationMoyen>> ou, BigDecimal solde) {
        List<ModeReglement> recoit = ou.entrySet().stream()
                .filter(e -> c.getId().equals(fin(e.getValue()).getIdCompte())).map(Map.Entry::getKey).toList();
        return new CompteDto(c.getId(), c.getNom(), c.getType(), c.getNumero(), c.getSoldeDepart(), c.getDepuis(), c.isFerme(), recoit, franc(solde));
    }

    private static BigDecimal franc(BigDecimal m) {
        return CalculFiscal.franc(m);
    }

    private static InvalidEntityException refus(String message) {
        return new InvalidEntityException(message, ErrorCodes.COMPTE_NOT_VALID);
    }
}
