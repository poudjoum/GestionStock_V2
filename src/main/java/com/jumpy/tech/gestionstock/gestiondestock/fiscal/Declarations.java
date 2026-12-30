package com.jumpy.tech.gestionstock.gestiondestock.fiscal;

import com.jumpy.tech.gestionstock.gestiondestock.config.security.service.UserDetailsImpl;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Entreprise;
import com.jumpy.tech.gestionstock.gestiondestock.exception.EntityNotFoundException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.ErrorCodes;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.CalculFiscal.Tva;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.DeclarationDto;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.EcheancierDto;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.FaiteDto;
import com.jumpy.tech.gestionstock.gestiondestock.promotion.Calendrier;
import com.jumpy.tech.gestionstock.gestiondestock.repository.DeclarationFiscaleRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.ReglagesFiscauxRepository;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Ce qu'il faut declarer, pour quand, et combien.
 *
 * Rien n'est envoye a l'administration : le commerce declare lui-meme, puis note que c'est fait. Les
 * montants se recalculent a chaque lecture jusque-la, et se figent ce jour-la.
 */
@Service
public class Declarations {

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final DateTimeFormatter MOIS = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.FRENCH);
    private static final Map<String, String> LIBELLES = Map.of(
            "PENSION", "Pension vieillesse", "FAMILLE", "Prestations familiales", "RISQUE", "Accidents du travail",
            "IRPP", "Impôt sur les salaires (IRPP)", "CAC", "Centimes additionnels communaux", "CFC", "Crédit foncier",
            "FNE", "Fonds national de l'emploi", "RAV", "Redevance audiovisuelle", "TDL", "Taxe de développement local");

    private final OptionFiscale option;
    private final ReglagesFiscauxRepository reglages;
    private final DeclarationFiscaleRepository declarations;
    private final LecteurChiffres lecteur;
    private final Calendrier calendrier;

    public Declarations(OptionFiscale option, ReglagesFiscauxRepository reglages, DeclarationFiscaleRepository declarations,
                        LecteurChiffres lecteur, Calendrier calendrier) {
        this.option = option;
        this.reglages = reglages;
        this.declarations = declarations;
        this.lecteur = lecteur;
        this.calendrier = calendrier;
    }

    @Transactional(readOnly = true)
    public EcheancierDto echeancier() {
        Entreprise e = option.exiger();
        ReglagesFiscaux r = reglages.findByIdEntreprise(e.getId()).orElse(null);
        if (r == null) {
            return new EcheancierDto(false, null, null, null, List.of(), List.of());
        }
        LocalDate aujourdhui = calendrier.aujourdhui();
        TreeMap<YearMonth, ChiffresDuMois> mois = lecteur.lire(e.getId(), YearMonth.from(r.getDepuis()).withMonth(1), YearMonth.from(aujourdhui));
        BigDecimal ventes = Fiscalite.ventesAnnee(r, mois, aujourdhui.getYear());
        return new EcheancierDto(true, r.getRegime(), ventes, CalculFiscal.plafondIgs(r.getActivite()),
                calculer(e, r, mois, aujourdhui), alertes(e, r, mois, ventes, aujourdhui));
    }

    @Transactional
    public EcheancierDto noterFaite(FaiteDto demande) {
        Entreprise e = option.exiger();
        LocalDate aujourdhui = calendrier.aujourdhui();
        EcheancierDto echeancier = echeancier();
        DeclarationDto d = echeancier.declarations().stream()
                .filter(x -> x.type() == demande.type() && x.debut().equals(demande.debut())).findFirst()
                .orElseThrow(() -> new EntityNotFoundException("Cette déclaration n'existe pas", ErrorCodes.DECLARATION_NOT_FOUND));
        if (d.etat() == EtatDeclaration.FAITE) {
            throw refus("Cette déclaration est déjà notée faite");
        }
        if (d.etat() == EtatDeclaration.EN_COURS) {
            throw refus("La période n'est pas finie : son montant va encore changer");
        }
        if (d.montant() == null && d.type() != TypeDeclaration.ANNUELLE) {
            throw refus(d.note());
        }
        if (demande.faiteLe() == null || demande.faiteLe().isAfter(aujourdhui) || !demande.faiteLe().isAfter(d.fin())) {
            throw refus("Le jour de la déclaration vient après la fin de la période, et pas après aujourd'hui");
        }
        // Le credit d'un mois passe au suivant : le figer avant celui d'avant le figerait faux.
        if (d.type() == TypeDeclaration.TVA) {
            echeancier.declarations().stream()
                    .filter(x -> x.type() == TypeDeclaration.TVA && x.etat() != EtatDeclaration.FAITE && x.debut().isBefore(d.debut()))
                    .min(Comparator.comparing(DeclarationDto::debut)).ifPresent(x -> {
                        throw refus("Notez d'abord la TVA de " + MOIS.format(x.debut()) + " : son crédit passe au mois suivant");
                    });
        }
        DeclarationFiscale faite = new DeclarationFiscale();
        faite.setIdEntreprise(e.getId());
        faite.setType(d.type());
        faite.setDebut(d.debut());
        faite.setFin(d.fin());
        faite.setMontant(d.montant());
        faite.setCreditReporte(d.creditReporte());
        faite.setLignes(new ArrayList<>(d.lignes()));
        faite.setFaiteLe(demande.faiteLe());
        String reference = StringUtils.hasText(demande.reference()) ? demande.reference().trim() : null;
        faite.setReference(reference == null || reference.length() <= 100 ? reference : reference.substring(0, 100));
        faite.setFaitePar(SecurityContextHolder.getContext().getAuthentication().getPrincipal() instanceof UserDetailsImpl u
                ? u.getUsername() : null);
        declarations.saveAndFlush(faite);
        return echeancier();
    }

    @Transactional
    public EcheancierDto retirer(Long id) {
        Entreprise e = option.exiger();
        DeclarationFiscale d = declarations.findByIdAndIdEntreprise(id, e.getId())
                .orElseThrow(() -> new EntityNotFoundException("Cette déclaration n'existe pas", ErrorCodes.DECLARATION_NOT_FOUND));
        if (d.getType() == TypeDeclaration.TVA && declarations.findAllByIdEntrepriseOrderByDebut(e.getId()).stream()
                .anyMatch(x -> x.getType() == TypeDeclaration.TVA && x.getDebut().isAfter(d.getDebut()))) {
            throw refus("Retirez d'abord les déclarations de TVA des mois suivants");
        }
        declarations.delete(d);
        declarations.flush();
        return echeancier();
    }

    // --- Le calcul ----------------------------------------------------------------------------

    private List<DeclarationDto> calculer(Entreprise e, ReglagesFiscaux r, TreeMap<YearMonth, ChiffresDuMois> mois, LocalDate aujourdhui) {
        Map<String, DeclarationFiscale> faites = new LinkedHashMap<>();
        for (DeclarationFiscale f : declarations.findAllByIdEntrepriseOrderByDebut(e.getId())) {
            faites.put(cle(f.getType(), f.getDebut()), f);
        }
        List<DeclarationDto> liste = new ArrayList<>();
        YearMonth depuis = YearMonth.from(r.getDepuis());
        YearMonth courant = YearMonth.from(aujourdhui);
        boolean reel = r.getRegime() == RegimeFiscal.REEL;

        BigDecimal credit = r.getCreditTva();
        for (YearMonth m = depuis; !m.isAfter(courant); m = m.plusMonths(1)) {
            ChiffresDuMois c = mois.get(m);
            LocalDate echeance = m.plusMonths(1).atDay(15);
            if (reel && e.isAssujettieTva()) {
                Tva t = CalculFiscal.tva(c.tvaCollectee.subtract(c.arrondiTva), c.tvaDeductible, credit);
                List<LigneDeclaration> lignes = new ArrayList<>(List.of(
                        new LigneDeclaration("TVA facturée à vos clients", c.tvaCollectee),
                        new LigneDeclaration("TVA payée à vos fournisseurs, récupérable", c.tvaDeductible.negate()),
                        new LigneDeclaration("Crédit de TVA du mois précédent", credit.negate())));
                if (c.arrondiTva.signum() != 0) {
                    lignes.add(1, new LigneDeclaration("Ventes arrondies au millier de francs (loi 2027)", c.arrondiTva.negate()));
                }
                DeclarationDto d = ligne(faites, TypeDeclaration.TVA, "TVA", m.atDay(1), m.atEndOfMonth(), echeance, aujourdhui,
                        t.aPayer(), t.creditReporte(), lignes, null);
                credit = d.creditReporte();
                liste.add(d);
            }
            if (reel) {
                BigDecimal acompte = CalculFiscal.acompte(c.ventes, m.getYear());
                BigDecimal centimes = CalculFiscal.centimes(acompte, m.getYear());
                liste.add(ligne(faites, TypeDeclaration.ACOMPTE, "Acompte d'impôt", m.atDay(1), m.atEndOfMonth(), echeance, aujourdhui,
                        acompte.add(centimes), ZERO, List.of(new LigneDeclaration("Ventes du mois, hors taxe", c.ventes),
                                new LigneDeclaration("Acompte : 2 % des ventes", acompte),
                                new LigneDeclaration("Part de la commune : 10 % de l'acompte", centimes)), null));
            }
            // Au reel comme a l'IGS, il se reverse chaque mois (article 470 ter, alinea 5).
            if (c.timbre.signum() > 0 || faites.containsKey(cle(TypeDeclaration.TIMBRE, m.atDay(1)))) {
                liste.add(ligne(faites, TypeDeclaration.TIMBRE, "Timbre sur les paiements en espèces", m.atDay(1), m.atEndOfMonth(), echeance,
                        aujourdhui, c.timbre, ZERO, List.of(new LigneDeclaration("Timbre reçu de vos clients : 1 %", c.timbre)),
                        "Vos clients vous l'ont remis en plus de leurs achats : ce n'est ni une vente, ni une dépense."));
            }
            salaires(liste, faites, TypeDeclaration.CNPS, "CNPS", List.of(m), mois, echeance, aujourdhui, ChiffresDuMois.CNPS);
            if (reel || r.isSalairesMensuels()) {
                salaires(liste, faites, TypeDeclaration.SALAIRES, "Impôts sur les salaires", List.of(m), mois, echeance, aujourdhui,
                        ChiffresDuMois.IMPOTS_SALAIRES);
            }
        }
        if (!reel) {
            impotUnique(liste, faites, r, mois, aujourdhui);
        }
        for (int annee = r.getDepuis().getYear() - 1; annee <= aujourdhui.getYear(); annee++) {
            BigDecimal ventes = Fiscalite.ventesAnnee(r, mois, annee);
            LocalDate echeance = CalculFiscal.echeanceAnnuelle(r, annee);
            boolean due = reel || ventes == null || ventes.compareTo(CalculFiscal.IGS_DSF) >= 0;
            if (due && !echeance.isBefore(r.getDepuis())) {
                liste.add(ligne(faites, TypeDeclaration.ANNUELLE, "Déclaration annuelle détaillée (DSF)", LocalDate.of(annee, 1, 1),
                        LocalDate.of(annee, 12, 31), echeance, aujourdhui, null, ZERO,
                        ventes == null ? List.of() : List.of(new LigneDeclaration("Ventes de l'année, hors taxe", ventes)),
                        "À faire avec votre comptable. Donnez-lui le classeur Excel du bilan de l'année."));
            }
        }
        // Ce qui a ete note reste lisible, meme apres un changement de regime.
        faites.values().forEach(f -> liste.add(figee(f, titre(f), echeanceDe(f), null)));
        liste.sort(Comparator.comparing(DeclarationDto::echeance).thenComparing(DeclarationDto::type).thenComparing(DeclarationDto::debut));
        return liste;
    }

    private void salaires(List<DeclarationDto> liste, Map<String, DeclarationFiscale> faites, TypeDeclaration type, String titre,
                          List<YearMonth> periode, TreeMap<YearMonth, ChiffresDuMois> mois, LocalDate echeance, LocalDate aujourdhui,
                          String[] codes) {
        List<ChiffresDuMois> chiffres = periode.stream().map(mois::get).filter(java.util.Objects::nonNull).toList();
        boolean brouillon = chiffres.stream().anyMatch(c -> c.paieEnBrouillon);
        if (!brouillon && chiffres.stream().noneMatch(c -> c.paieValidee)) {
            return;
        }
        List<LigneDeclaration> lignes = new ArrayList<>();
        BigDecimal total = ZERO;
        for (String code : codes) {
            BigDecimal somme = chiffres.stream().map(c -> c.cotisations(code)).reduce(ZERO, BigDecimal::add);
            total = total.add(somme);
            lignes.add(new LigneDeclaration(LIBELLES.get(code), somme));
        }
        liste.add(ligne(faites, type, titre, periode.get(0).atDay(1), periode.get(periode.size() - 1).atEndOfMonth(), echeance, aujourdhui,
                brouillon ? null : total, ZERO, brouillon ? List.of() : lignes,
                brouillon ? "La paie n'est pas encore validée : validez-la pour connaître le montant" : null));
    }

    private void impotUnique(List<DeclarationDto> liste, Map<String, DeclarationFiscale> faites, ReglagesFiscaux r,
                             TreeMap<YearMonth, ChiffresDuMois> mois, LocalDate aujourdhui) {
        LocalDate depuis = r.getDepuis();
        if (!r.isIgsTrimestriel()) {
            for (int annee = depuis.getYear() - 1; annee <= aujourdhui.getYear(); annee++) {
                LocalDate echeance = LocalDate.of(annee + 1, 4, 15);
                if (echeance.isBefore(depuis)) {
                    continue;
                }
                BigDecimal ventes = Fiscalite.ventesAnnee(r, mois, annee);
                liste.add(ligne(faites, TypeDeclaration.IGS, "Impôt unique (IGS)", LocalDate.of(annee, 1, 1), LocalDate.of(annee, 12, 31),
                        echeance, aujourdhui, ventes == null ? null : CalculFiscal.igs(ventes, r.isAdherentCga(), annee), ZERO,
                        ventes == null ? List.of() : List.of(new LigneDeclaration("Ventes de l'année, hors taxe", ventes)),
                        ventes == null ? "Indiquez les ventes de " + annee + " dans les réglages" : null));
            }
        }
        // Les trimestres : l'impot unique si le commerce l'a choisi, et les retenues sur salaires.
        BigDecimal deja = ZERO;
        int annee = 0;
        int suivis = 0;
        for (YearMonth t = trimestre(YearMonth.from(depuis)).minusMonths(3); !t.atDay(1).isAfter(aujourdhui); t = t.plusMonths(3)) {
            YearMonth dernier = t.plusMonths(2);
            LocalDate echeance = dernier.plusMonths(1).atDay(15);
            boolean avantLOutil = dernier.isBefore(YearMonth.from(depuis));
            if (avantLOutil) {
                continue;
            }
            if (!r.isSalairesMensuels()) {
                salaires(liste, faites, TypeDeclaration.SALAIRES, "Impôts sur les salaires", List.of(t, t.plusMonths(1), dernier), mois,
                        echeance, aujourdhui, ChiffresDuMois.IMPOTS_SALAIRES);
            }
            if (!r.isIgsTrimestriel()) {
                continue;
            }
            if (annee != t.getYear()) {
                annee = t.getYear();
                deja = ZERO;
                suivis = 0;
            }
            suivis++;
            int rang = dernier.getMonthValue() / 3;
            // La loi fixe un tarif par an, sans dire comment le couper en quatre : on prend le quart du
            // tarif au rythme de l'annee, et le quatrieme trimestre solde sur les ventes reelles.
            BigDecimal cumul = cumul(r, mois, dernier);
            BigDecimal rythme = cumul.multiply(BigDecimal.valueOf(4)).divide(BigDecimal.valueOf(rang), 0, RoundingMode.HALF_UP);
            BigDecimal du = CalculFiscal.impot(CalculFiscal.igs(rythme, r.isAdherentCga(), annee).multiply(BigDecimal.valueOf(suivis))
                    .divide(BigDecimal.valueOf(4), 2, RoundingMode.HALF_UP), annee).subtract(deja).max(ZERO);
            DeclarationDto d = ligne(faites, TypeDeclaration.IGS, "Impôt unique (IGS)", t.atDay(1), dernier.atEndOfMonth(), echeance,
                    aujourdhui, du, ZERO, List.of(new LigneDeclaration("Ventes depuis janvier, hors taxe", cumul),
                            new LigneDeclaration("Ventes de l'année à ce rythme", rythme),
                            new LigneDeclaration("Déjà compté aux trimestres précédents", deja)), null);
            deja = deja.add(d.montant());
            liste.add(d);
        }
    }

    private static BigDecimal cumul(ReglagesFiscaux r, TreeMap<YearMonth, ChiffresDuMois> mois, YearMonth jusqua) {
        return Fiscalite.ventesAnnee(r, mois.headMap(jusqua, true), jusqua.getYear());
    }

    private static YearMonth trimestre(YearMonth m) {
        return m.withMonth((m.getMonthValue() - 1) / 3 * 3 + 1);
    }

    /** La ligne calculee, ou celle qui a ete figee ; `faites` perd celles qui ont trouve leur place. */
    private static DeclarationDto ligne(Map<String, DeclarationFiscale> faites, TypeDeclaration type, String titre, LocalDate debut,
                                        LocalDate fin, LocalDate echeance, LocalDate aujourdhui, BigDecimal montant, BigDecimal credit,
                                        List<LigneDeclaration> lignes, String note) {
        String complet = titre + " – " + periode(debut, fin);
        DeclarationFiscale f = faites.get(cle(type, debut));
        if (f != null && f.getFin().equals(fin)) {
            faites.remove(cle(type, debut));
            boolean change = montant != null && (f.getMontant() == null || montant.compareTo(f.getMontant()) != 0
                    || credit.compareTo(f.getCreditReporte()) != 0);
            return figee(f, complet, echeance, change ? montant : null);
        }
        EtatDeclaration etat = !fin.isBefore(aujourdhui) ? EtatDeclaration.EN_COURS
                : aujourdhui.isAfter(echeance) ? EtatDeclaration.EN_RETARD : EtatDeclaration.A_FAIRE;
        return new DeclarationDto(null, type, complet, debut, fin, echeance, etat, montant, credit, lignes, note, null, null, null);
    }

    private static DeclarationDto figee(DeclarationFiscale f, String titre, LocalDate echeance, BigDecimal actuel) {
        return new DeclarationDto(f.getId(), f.getType(), titre, f.getDebut(), f.getFin(), echeance, EtatDeclaration.FAITE, f.getMontant(),
                f.getCreditReporte(), List.copyOf(f.getLignes()), null, f.getFaiteLe(), f.getReference(), actuel);
    }

    private static String titre(DeclarationFiscale f) {
        return switch (f.getType()) {
            case TVA -> "TVA";
            case ACOMPTE -> "Acompte d'impôt";
            case TIMBRE -> "Timbre sur les paiements en espèces";
            case SALAIRES -> "Impôts sur les salaires";
            case CNPS -> "CNPS";
            case IGS -> "Impôt unique (IGS)";
            case ANNUELLE -> "Déclaration annuelle détaillée (DSF)";
        } + " – " + periode(f.getDebut(), f.getFin());
    }

    private static LocalDate echeanceDe(DeclarationFiscale f) {
        return f.getFin().plusDays(15);
    }

    static String periode(LocalDate debut, LocalDate fin) {
        if (debut.plusYears(1).minusDays(1).equals(fin)) {
            return String.valueOf(debut.getYear());
        }
        if (debut.plusMonths(3).minusDays(1).equals(fin)) {
            int rang = fin.getMonthValue() / 3;
            return (rang == 1 ? "1er" : rang + "e") + " trimestre " + debut.getYear();
        }
        return MOIS.format(debut);
    }

    private static String cle(TypeDeclaration type, LocalDate debut) {
        return type + "|" + debut;
    }

    private static List<String> alertes(Entreprise e, ReglagesFiscaux r, TreeMap<YearMonth, ChiffresDuMois> mois, BigDecimal ventes,
                                        LocalDate aujourdhui) {
        List<String> alertes = new ArrayList<>();
        BigDecimal plafond = CalculFiscal.plafondIgs(r.getActivite());
        if (r.getRegime() == RegimeFiscal.IGS) {
            if (ventes.compareTo(plafond) >= 0) {
                alertes.add("Vos ventes de l'année atteignent " + francs(ventes) + " : au-dessus de " + francs(plafond)
                        + ", l'impôt unique (IGS) ne s'applique plus. Voyez votre comptable, puis passez au régime du réel dans les réglages.");
            } else if (ventes.compareTo(plafond.multiply(new BigDecimal("0.8"))) >= 0) {
                alertes.add("Vos ventes de l'année atteignent " + francs(ventes) + ". À " + francs(plafond)
                        + ", vous passerez au régime du réel, avec la TVA et des déclarations chaque mois. Préparez-le avec votre comptable.");
            }
            if (e.isAssujettieTva()) {
                alertes.add("Vos factures portent la TVA, alors qu'un commerce à l'impôt unique (IGS) ne la facture pas. "
                        + "Corrigez dans « Le magasin », ou changez de régime.");
            }
        } else if (!e.isAssujettieTva()) {
            alertes.add("Au régime du réel, vos factures doivent porter la TVA. Activez-la dans « Le magasin » : sans elle, aucune TVA n'est calculée ici.");
        }
        if (r.getRegime() == RegimeFiscal.REEL && e.isAssujettieTva()) {
            long nombre = 0;
            BigDecimal montant = ZERO;
            YearMonth debut = YearMonth.from(aujourdhui).minusMonths(1);
            for (ChiffresDuMois c : mois.tailMap(debut.isBefore(YearMonth.from(r.getDepuis())) ? YearMonth.from(r.getDepuis()) : debut, true).values()) {
                nombre += c.ventesSansFacture;
                montant = montant.add(c.montantSansFacture);
            }
            if (nombre > 0) {
                alertes.add(nombre + " vente(s) récente(s) sans facture, pour " + francs(montant)
                        + " : leur TVA manque dans le calcul. Émettez leur facture.");
            }
        }
        return alertes;
    }

    static String francs(BigDecimal montant) {
        return NumberFormat.getIntegerInstance(Locale.FRENCH).format(montant).replace('\u202f', ' ').replace('\u00a0', ' ') + " F";
    }

    private static InvalidEntityException refus(String message) {
        return new InvalidEntityException(message, ErrorCodes.DECLARATION_NOT_VALID);
    }
}
