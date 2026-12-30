package com.jumpy.tech.gestionstock.gestiondestock.fiscal;

import com.jumpy.tech.gestionstock.gestiondestock.entities.Entreprise;
import com.jumpy.tech.gestionstock.gestiondestock.exception.ErrorCodes;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.BilanDto;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.PeriodeBilan;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.PosteDto;
import com.jumpy.tech.gestionstock.gestiondestock.promotion.Calendrier;
import com.jumpy.tech.gestionstock.gestiondestock.repository.ReglagesFiscauxRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * Le bilan de gestion d'un mois, d'un trimestre ou d'une annee : ce que le commerce a gagne.
 *
 * Ce n'est pas le bilan comptable OHADA — il manque les amortissements, les stocks d'ouverture et de
 * cloture, les emprunts. C'est la matiere que le comptable reprend pour l'etablir.
 */
@Service
public class Bilans {

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final BigDecimal DOUZE = BigDecimal.valueOf(12);

    private final OptionFiscale option;
    private final ReglagesFiscauxRepository reglages;
    private final LecteurChiffres lecteur;
    private final Calendrier calendrier;

    public Bilans(OptionFiscale option, ReglagesFiscauxRepository reglages, LecteurChiffres lecteur, Calendrier calendrier) {
        this.option = option;
        this.reglages = reglages;
        this.lecteur = lecteur;
        this.calendrier = calendrier;
    }

    @Transactional(readOnly = true)
    public BilanDto dresser(PeriodeBilan periode, LocalDate jour) {
        Entreprise e = option.exiger();
        LocalDate aujourdhui = calendrier.aujourdhui();
        YearMonth courant = YearMonth.from(aujourdhui);
        YearMonth m = YearMonth.from(jour);
        YearMonth debut = switch (periode) {
            case MOIS -> m;
            case TRIMESTRE -> m.withMonth((m.getMonthValue() - 1) / 3 * 3 + 1);
            case ANNEE -> m.withMonth(1);
        };
        int duree = switch (periode) {
            case MOIS -> 1;
            case TRIMESTRE -> 3;
            case ANNEE -> 12;
        };
        if (debut.isAfter(courant) || debut.getYear() < 2000) {
            throw new InvalidEntityException("Cette période n'a pas encore commencé", ErrorCodes.DECLARATION_NOT_VALID);
        }
        YearMonth fin = debut.plusMonths(duree - 1L);
        YearMonth dernier = fin.isAfter(courant) ? courant : fin;
        YearMonth debutPrecedent = debut.minusMonths(duree);
        TreeMap<YearMonth, ChiffresDuMois> mois = lecteur.lire(e.getId(), debutPrecedent.withMonth(1), courant);
        List<ChiffresDuMois> ici = List.copyOf(mois.subMap(debut, true, dernier, true).values());
        List<ChiffresDuMois> avant = List.copyOf(mois.subMap(debutPrecedent, true, debut, false).values());
        ReglagesFiscaux r = reglages.findByIdEntreprise(e.getId()).orElse(null);

        Tableau t = new Tableau(ici, avant);
        t.ajouter("VENTES", "Ventes hors taxe", true, c -> c.ventes);
        t.ajouter("COUT", "Coût d'achat des marchandises vendues", false, c -> c.cout);
        t.ajouter("MARGE", "Marge sur les ventes", true, c -> c.ventes.subtract(c.cout));
        t.ajouter("PERTES", "Casse, pertes et écarts d'inventaire", false, c -> c.pertes);
        for (CategorieDepense k : CategorieDepense.values()) {
            if (k.charge()) {
                t.ajouterSiUtile("DEPENSE_" + k, k.libelle(), c -> c.depenses.getOrDefault(k, ZERO));
            }
        }
        TreeSet<String> caisse = new TreeSet<>();
        ici.forEach(c -> caisse.addAll(c.sortiesDeCaisse.keySet()));
        avant.forEach(c -> caisse.addAll(c.sortiesDeCaisse.keySet()));
        for (String k : caisse) {
            t.ajouterSiUtile("CAISSE_" + k, "Payé par la caisse : " + k, c -> c.sortiesDeCaisse.getOrDefault(k, ZERO));
        }
        t.ajouterSiUtile("SALAIRES", "Salaires bruts", c -> c.salaires);
        t.ajouterSiUtile("CHARGES_PATRONALES", "Cotisations payées par le commerce sur les salaires", c -> c.chargesPatronales);
        t.ajouter("RESULTAT", "Bénéfice estimé avant impôt", true, Bilans::resultat);
        if (r != null) {
            List<BigDecimal> impots = new ArrayList<>();
            List<BigDecimal> impotsAvant = new ArrayList<>();
            mois.forEach((k, c) -> {
                BigDecimal impot = impot(r, mois, k, courant);
                if (!k.isBefore(debut) && !k.isAfter(dernier)) {
                    impots.add(impot);
                } else if (!k.isBefore(debutPrecedent) && k.isBefore(debut)) {
                    impotsAvant.add(impot);
                }
            });
            t.impots(r.getRegime() == RegimeFiscal.REEL ? "Acomptes d'impôt (2,2 % des ventes)" : "Impôt unique (IGS), part de la période",
                    impots, impotsAvant);
        }

        Tableau hors = new Tableau(ici, avant);
        hors.ajouterSiUtile("MARCHANDISES", "Achats de marchandises notés en dépense", c -> c.depenses.getOrDefault(CategorieDepense.MARCHANDISES, ZERO));
        hors.ajouterSiUtile("MATERIEL", "Matériel et équipement achetés", c -> c.depenses.getOrDefault(CategorieDepense.MATERIEL, ZERO));
        if (r != null && r.getRegime() == RegimeFiscal.REEL) {
            hors.ajouterSiUtile("TVA_COLLECTEE", "TVA facturée à vos clients", c -> c.tvaCollectee);
            hors.ajouterSiUtile("TVA_DEDUCTIBLE", "TVA récupérable sur vos dépenses", c -> c.tvaDeductible);
        }
        return new BilanDto(debut.atDay(1), fin.atEndOfMonth(), debutPrecedent.atDay(1), debut.atDay(1).minusDays(1),
                !fin.atEndOfMonth().isBefore(aujourdhui), mois.subMap(debut, true, dernier, true).keySet().stream().map(x -> x.atDay(1)).toList(),
                t.postes, hors.postes, alertes(r, mois, debut, dernier, aujourdhui));
    }

    private static BigDecimal resultat(ChiffresDuMois c) {
        BigDecimal charges = c.cout.add(c.pertes).add(c.salaires).add(c.chargesPatronales);
        for (var d : c.depenses.entrySet()) {
            if (d.getKey().charge()) {
                charges = charges.add(d.getValue());
            }
        }
        for (BigDecimal s : c.sortiesDeCaisse.values()) {
            charges = charges.add(s);
        }
        return c.ventes.subtract(charges);
    }

    private static BigDecimal impot(ReglagesFiscaux r, TreeMap<YearMonth, ChiffresDuMois> mois, YearMonth m, YearMonth courant) {
        if (r.getRegime() == RegimeFiscal.REEL) {
            BigDecimal acompte = CalculFiscal.acompte(mois.get(m).ventes, m.getYear());
            return acompte.add(CalculFiscal.centimes(acompte, m.getYear()));
        }
        BigDecimal ventes = Fiscalite.ventesAnnee(r, mois, m.getYear());
        if (ventes == null) {
            ventes = mois.entrySet().stream().filter(x -> x.getKey().getYear() == m.getYear())
                    .map(x -> x.getValue().ventes).reduce(ZERO, BigDecimal::add);
        }
        if (ventes.signum() == 0) {
            return ZERO;
        }
        if (m.getYear() == courant.getYear()) {
            // L'annee n'est pas finie : le tarif se lit sur les ventes qu'elle fera a ce rythme.
            ventes = ventes.multiply(DOUZE).divide(BigDecimal.valueOf(courant.getMonthValue()), 0, RoundingMode.HALF_UP);
        }
        return CalculFiscal.igs(ventes, r.isAdherentCga(), m.getYear()).divide(DOUZE, 0, RoundingMode.HALF_UP);
    }

    private static List<String> alertes(ReglagesFiscaux r, TreeMap<YearMonth, ChiffresDuMois> mois, YearMonth debut,
                                        YearMonth dernier, LocalDate aujourdhui) {
        List<String> alertes = new ArrayList<>();
        BigDecimal sansCout = ZERO;
        List<String> sansPaie = new ArrayList<>();
        int sansDepense = 0;
        // Avant la premiere paie faite ici, les salaires se tenaient ailleurs : rien a reclamer.
        YearMonth premierePaie = mois.entrySet().stream().filter(x -> x.getValue().paieValidee || x.getValue().paieEnBrouillon)
                .map(java.util.Map.Entry::getKey).findFirst().orElse(null);
        for (var x : mois.subMap(debut, true, dernier, true).entrySet()) {
            ChiffresDuMois c = x.getValue();
            sansCout = sansCout.add(c.ventesSansCout);
            sansDepense += c.ventes.signum() > 0 && c.depenses.isEmpty() && c.sortiesDeCaisse.isEmpty() ? 1 : 0;
            boolean fini = x.getKey().atEndOfMonth().isBefore(aujourdhui);
            if (c.paieEnBrouillon || (fini && premierePaie != null && x.getKey().isAfter(premierePaie) && !c.paieValidee)) {
                sansPaie.add(Declarations.periode(x.getKey().atDay(1), x.getKey().atEndOfMonth()));
            }
        }
        if (sansCout.signum() > 0) {
            alertes.add(Declarations.francs(sansCout) + " de ventes concernent des articles dont le prix d'achat est inconnu : "
                    + "le bénéfice affiché est trop beau. Enregistrez leurs achats dans « Commandes ».");
        }
        if (sansDepense > 0) {
            alertes.add("Aucune dépense notée pour " + sansDepense + " mois où vous avez vendu : le bénéfice affiché est trop beau. "
                    + "Ajoutez le loyer, l'électricité et vos autres frais dans « Dépenses ».");
        }
        if (!sansPaie.isEmpty()) {
            alertes.add("Paie non validée : " + String.join(", ", sansPaie) + ". Ces salaires ne sont pas comptés.");
        }
        if (r == null) {
            alertes.add("Choisissez votre régime dans les réglages : l'impôt s'ajoutera au bilan.");
        }
        return alertes;
    }

    /** Une ligne par poste, une colonne par mois, et le total de la periode d'avant. */
    private static final class Tableau {
        private final List<ChiffresDuMois> ici;
        private final List<ChiffresDuMois> avant;
        private final List<PosteDto> postes = new ArrayList<>();

        private Tableau(List<ChiffresDuMois> ici, List<ChiffresDuMois> avant) {
            this.ici = ici;
            this.avant = avant;
        }

        private void ajouter(String code, String libelle, boolean total, Function<ChiffresDuMois, BigDecimal> valeur) {
            poste(code, libelle, total, ici.stream().map(valeur).toList(), avant.stream().map(valeur).toList());
        }

        private void ajouterSiUtile(String code, String libelle, Function<ChiffresDuMois, BigDecimal> valeur) {
            List<BigDecimal> parMois = ici.stream().map(valeur).toList();
            List<BigDecimal> precedents = avant.stream().map(valeur).toList();
            if (parMois.stream().anyMatch(v -> v.signum() != 0) || precedents.stream().anyMatch(v -> v.signum() != 0)) {
                poste(code, libelle, false, parMois, precedents);
            }
        }

        private void impots(String libelle, List<BigDecimal> parMois, List<BigDecimal> precedents) {
            List<BigDecimal> net = new ArrayList<>();
            for (int i = 0; i < ici.size(); i++) {
                net.add(resultat(ici.get(i)).subtract(parMois.get(i)));
            }
            List<BigDecimal> netPrecedent = new ArrayList<>();
            for (int i = 0; i < avant.size(); i++) {
                netPrecedent.add(resultat(avant.get(i)).subtract(precedents.get(i)));
            }
            poste("IMPOT", libelle, false, parMois, precedents);
            poste("NET", "Bénéfice estimé après cet impôt", true, net, netPrecedent);
        }

        private void poste(String code, String libelle, boolean total, List<BigDecimal> parMois, List<BigDecimal> precedents) {
            postes.add(new PosteDto(code, libelle, total, somme(parMois), somme(precedents), parMois));
        }

        private static BigDecimal somme(List<BigDecimal> valeurs) {
            return valeurs.stream().reduce(ZERO, BigDecimal::add);
        }
    }
}
