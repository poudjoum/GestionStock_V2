package com.jumpy.tech.gestionstock.gestiondestock.paie;

import com.jumpy.tech.gestionstock.gestiondestock.fiscal.CalculFiscal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Un bulletin, calcule. Rien que de l'arithmetique : ni base, ni date, ni commerce — ce qui permet de
 * le verifier sur des exemples publies.
 *
 * Tout s'arrondit au franc, ligne par ligne : le net imprime est exactement la somme de ce qu'on lit.
 * Des 2027, les impots s'arrondissent au franc inferieur (article L 7 quater) ; la CNPS n'en est pas un.
 */
public final class CalculPaie {

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final BigDecimal CENT = BigDecimal.valueOf(100);
    private static final BigDecimal MILLE = BigDecimal.valueOf(1000);

    private CalculPaie() {
    }

    public record Prime(String libelle, BigDecimal montant, boolean imposable, boolean lieeAuTravail) {
    }

    public record Avantages(boolean logement, boolean electricite, boolean eau, boolean nourriture, int domestiques,
                            int vehicules, boolean telephone, boolean carburant, boolean gardiennage, boolean internet) {
        public static final Avantages AUCUN = new Avantages(false, false, false, false, 0, 0, false, false, false, false);
    }

    public record HeuresSup(BigDecimal jour1, BigDecimal jour2, BigDecimal jour3, BigDecimal dimanche, BigDecimal nuit) {
        public static final HeuresSup AUCUNE = new HeuresSup(ZERO, ZERO, ZERO, ZERO, ZERO);
    }

    /**
     * Les dispenses du Code general des impots. Aucune ne touche la CNPS.
     * - HANDICAP, article 124 quater : ni IRPP, ni taxe de developpement local, ni credit foncier des deux
     *   parts, ni FNE. La redevance audiovisuelle n'est pas citee par la circulaire : elle reste due.
     * - PREMIER_EMPLOI, article 105 : le commerce seul est exempte, de sa part du credit foncier et du FNE.
     */
    public enum Dispense {
        AUCUNE(null), HANDICAP("Dispense d'impôts : carte d'invalidité"), PREMIER_EMPLOI("Charges réduites : premier emploi");

        private final String libelle;

        Dispense(String libelle) {
            this.libelle = libelle;
        }
    }

    /** Ce qu'il reste a rendre sur une avance, et ce qu'on en reprend d'ordinaire chaque mois. */
    public record ARendre(Long idAvance, TypeAvance type, BigDecimal reste, BigDecimal mensualite) {
    }

    public record Entree(BigDecimal salaireBase, BigDecimal heuresHebdo, int anciennete, boolean primeAnciennete,
                         List<Prime> primes, List<Prime> primesDuMois, BigDecimal transport, Avantages avantages,
                         BigDecimal joursOuvrables, BigDecimal joursPayes, HeuresSup heuresSup, RegimeCnps regime,
                         GroupeRisque groupe, List<ARendre> avances, Dispense dispense) {
    }

    public record Ligne(String code, String libelle, BigDecimal base, BigDecimal taux, BigDecimal gain,
                        BigDecimal retenue, BigDecimal tauxPatronal, BigDecimal chargePatronale) {
    }

    public record Reprise(Long idAvance, BigDecimal montant) {
    }

    public record Resultat(List<Ligne> lignes, List<Reprise> reprises, BigDecimal brut, BigDecimal brutTaxable,
                           BigDecimal baseCnps, BigDecimal retenues, BigDecimal chargesPatronales, BigDecimal avances,
                           BigDecimal netAPayer) {
    }

    /** `annee` : celle du mois paye. */
    public static Resultat calculer(Entree e, Bareme b, int annee) {
        List<Ligne> lignes = new ArrayList<>();

        // --- Les gains : un mois incomplet se paie au prorata des jours ouvrables.
        BigDecimal base = prorata(e.salaireBase(), e);
        gain(lignes, "SALAIRE", "Salaire de base", e.joursPayes(), null, base);
        BigDecimal imposable = base;
        BigDecimal libre = ZERO;
        BigDecimal horaire = e.salaireBase();

        BigDecimal tauxAnciennete = e.primeAnciennete() ? b.tauxAnciennete(e.anciennete()) : ZERO;
        BigDecimal anciennete = pourcent(base, tauxAnciennete);
        gain(lignes, "ANCIENNETE", "Prime d'ancienneté", base, tauxAnciennete, anciennete);
        imposable = imposable.add(anciennete);

        for (Prime p : e.primes()) {
            BigDecimal montant = prorata(p.montant(), e);
            gain(lignes, "PRIME", p.libelle(), null, null, montant);
            imposable = imposable.add(p.imposable() ? montant : ZERO);
            libre = libre.add(p.imposable() ? ZERO : montant);
            horaire = horaire.add(p.lieeAuTravail() ? p.montant() : ZERO);
        }
        for (Prime p : e.primesDuMois()) {
            gain(lignes, "PRIME", p.libelle(), null, null, p.montant());
            imposable = imposable.add(p.imposable() ? p.montant() : ZERO);
            libre = libre.add(p.imposable() ? ZERO : p.montant());
        }

        BigDecimal tauxHoraire = horaire.divide(heuresMensuelles(e.heuresHebdo()), 6, RoundingMode.HALF_UP);
        HeuresSup h = e.heuresSup();
        BigDecimal[] heures = {h.jour1(), h.jour2(), h.jour3(), h.dimanche(), h.nuit()};
        BigDecimal[] majorations = {b.hsJour1(), b.hsJour2(), b.hsJour3(), b.hsDimanche(), b.hsNuit()};
        String[] noms = {"Heures sup. (8 premières)", "Heures sup. (8 suivantes)", "Heures sup. (au-delà)",
                "Heures sup. du dimanche", "Heures sup. de nuit"};
        for (int i = 0; i < heures.length; i++) {
            BigDecimal taux = CENT.add(majorations[i]);
            BigDecimal montant = franc(tauxHoraire.multiply(heures[i]).multiply(taux).divide(CENT, 6, RoundingMode.HALF_UP));
            gain(lignes, "HEURES_SUP", noms[i], heures[i], taux, montant);
            imposable = imposable.add(montant);
        }

        BigDecimal transport = prorata(e.transport(), e);
        gain(lignes, "TRANSPORT", "Indemnité de transport", null, null, transport);
        libre = libre.add(transport);
        BigDecimal brut = imposable.add(libre);

        // --- Les avantages en nature : imposes et cotises, jamais verses.
        Avantages a = e.avantages();
        BigDecimal tauxAvantages = (a.logement() ? b.avantageLogement() : ZERO)
                .add(a.electricite() ? b.avantageElectricite() : ZERO)
                .add(a.eau() ? b.avantageEau() : ZERO)
                .add(a.nourriture() ? b.avantageNourriture() : ZERO)
                .add(a.telephone() ? b.avantageTelephone() : ZERO)
                .add(a.carburant() ? b.avantageCarburant() : ZERO)
                .add(a.gardiennage() ? b.avantageGardiennage() : ZERO)
                .add(a.internet() ? b.avantageInternet() : ZERO)
                .add(b.avantageDomestique().multiply(BigDecimal.valueOf(a.domestiques())))
                .add(b.avantageVehicule().multiply(BigDecimal.valueOf(a.vehicules())));
        BigDecimal nature = pourcent(imposable, tauxAvantages);
        if (nature.signum() > 0) {
            lignes.add(new Ligne("AVANTAGES", "Avantages en nature (évalués, non versés)", nature, tauxAvantages, null, null, null, null));
        }
        BigDecimal taxable = imposable.add(nature);
        BigDecimal baseCnps = taxable.min(b.plafondCnps());

        // --- Les retenues et les charges.
        BigDecimal pension = pourcent(baseCnps, b.pensionSalarie());
        cotisation(lignes, "PENSION", "CNPS – pension vieillesse", baseCnps, b.pensionSalarie(), pension,
                b.pensionEmployeur(), pourcent(baseCnps, b.pensionEmployeur()));
        cotisation(lignes, "FAMILLE", "CNPS – prestations familiales", baseCnps, null, null,
                b.tauxFamille(e.regime()), pourcent(baseCnps, b.tauxFamille(e.regime())));
        cotisation(lignes, "RISQUE", "CNPS – accidents du travail", taxable, null, null,
                b.tauxRisque(e.groupe()), pourcent(taxable, b.tauxRisque(e.groupe())));

        boolean handicap = e.dispense() == Dispense.HANDICAP;
        boolean imposableCeMois = !handicap && taxable.compareTo(b.seuilImposition()) >= 0;
        BigDecimal irpp = handicap ? ZERO : b.irppMensuel(taxable, pension, annee);
        cotisation(lignes, "IRPP", "IRPP", taxable, null, irpp, null, null);
        cotisation(lignes, "CAC", "Centimes additionnels communaux", irpp, b.cac(), impot(irpp, b.cac(), annee), null, null);
        // Loi 90/050 : la base s'arrete au millier inferieur, et l'enseignement prive ne doit pas la part patronale.
        BigDecimal milliers = taxable.divideToIntegralValue(MILLE).multiply(MILLE);
        boolean patronale = e.dispense() == Dispense.AUCUNE && e.regime() != RegimeCnps.ENSEIGNEMENT;
        cotisation(lignes, "CFC", "Crédit foncier", milliers, imposableCeMois ? b.cfcSalarie() : null,
                imposableCeMois ? impot(milliers, b.cfcSalarie(), annee) : null,
                patronale ? b.cfcEmployeur() : null, patronale ? impot(milliers, b.cfcEmployeur(), annee) : null);
        cotisation(lignes, "FNE", "Fonds national de l'emploi", milliers, null, null,
                patronale ? b.fne() : null, patronale ? impot(milliers, b.fne(), annee) : null);
        cotisation(lignes, "RAV", "Redevance audiovisuelle", taxable, null, Bareme.montant(b.redevance(), taxable), null, null);
        BigDecimal local = handicap || base.signum() == 0 ? ZERO
                : CalculFiscal.impot(Bareme.montant(b.developpementLocal(), e.salaireBase())
                        .divide(BigDecimal.valueOf(12), 6, RoundingMode.HALF_UP), annee);
        cotisation(lignes, "TDL", "Taxe de développement local", e.salaireBase(), null, local, null, null);
        if (e.dispense() != Dispense.AUCUNE) {
            lignes.add(new Ligne("DISPENSE", e.dispense().libelle, null, null, null, null, null, null));
        }

        BigDecimal retenues = somme(lignes, Ligne::retenue);
        BigDecimal charges = somme(lignes, Ligne::chargePatronale);
        BigDecimal net = brut.subtract(retenues).max(ZERO);

        // --- Les avances, apres tout le reste : l'acompte en entier, l'avance dans la limite legale.
        List<Reprise> reprises = new ArrayList<>();
        BigDecimal repris = ZERO;
        BigDecimal saisissable = franc(Bareme.progressif(b.partSaisissable(), net));
        for (TypeAvance type : TypeAvance.values()) {
            for (ARendre avance : e.avances()) {
                if (avance.type() != type) {
                    continue;
                }
                BigDecimal voulu = avance.reste().min(avance.mensualite());
                BigDecimal possible = net.subtract(repris);
                if (type == TypeAvance.AVANCE) {
                    possible = possible.min(saisissable);
                }
                BigDecimal montant = voulu.min(possible);
                if (montant.signum() <= 0) {
                    continue;
                }
                reprises.add(new Reprise(avance.idAvance(), montant));
                repris = repris.add(montant);
                if (type == TypeAvance.AVANCE) {
                    saisissable = saisissable.subtract(montant);
                }
                lignes.add(new Ligne(type.name(), type == TypeAvance.ACOMPTE ? "Acompte repris" : "Remboursement d'avance",
                        avance.reste(), null, null, montant, null, null));
            }
        }
        return new Resultat(List.copyOf(lignes), List.copyOf(reprises), brut, taxable, baseCnps, retenues, charges,
                repris, net.subtract(repris));
    }

    /** 173 heures un tiers pour 40 h par semaine, 200 pour 48 h (decret 95/677, article 14). */
    static BigDecimal heuresMensuelles(BigDecimal hebdo) {
        return hebdo.compareTo(BigDecimal.valueOf(48)) == 0 ? BigDecimal.valueOf(200)
                : hebdo.multiply(BigDecimal.valueOf(52)).divide(BigDecimal.valueOf(12), 6, RoundingMode.HALF_UP);
    }

    private static BigDecimal prorata(BigDecimal montant, Entree e) {
        if (e.joursOuvrables().signum() == 0 || e.joursPayes().compareTo(e.joursOuvrables()) >= 0) {
            return montant;
        }
        return montant.multiply(e.joursPayes().max(ZERO)).divide(e.joursOuvrables(), 0, RoundingMode.HALF_UP);
    }

    private static void gain(List<Ligne> lignes, String code, String libelle, BigDecimal base, BigDecimal taux, BigDecimal montant) {
        if (montant.signum() > 0 || "SALAIRE".equals(code)) {
            lignes.add(new Ligne(code, libelle, base, taux, montant, null, null, null));
        }
    }

    private static void cotisation(List<Ligne> lignes, String code, String libelle, BigDecimal base, BigDecimal taux,
                                   BigDecimal retenue, BigDecimal tauxPatronal, BigDecimal charge) {
        boolean retenu = retenue != null && retenue.signum() > 0;
        boolean facture = charge != null && charge.signum() > 0;
        if (retenu || facture) {
            lignes.add(new Ligne(code, libelle, base, retenu ? taux : null, null, retenu ? retenue : null,
                    facture ? tauxPatronal : null, facture ? charge : null));
        }
    }

    private static BigDecimal somme(List<Ligne> lignes, java.util.function.Function<Ligne, BigDecimal> quoi) {
        return lignes.stream().map(quoi).filter(java.util.Objects::nonNull).reduce(ZERO, BigDecimal::add);
    }

    private static BigDecimal pourcent(BigDecimal montant, BigDecimal taux) {
        return montant.multiply(taux).divide(CENT, 0, RoundingMode.HALF_UP);
    }

    private static BigDecimal impot(BigDecimal base, BigDecimal taux, int annee) {
        return CalculFiscal.impot(base.multiply(taux).divide(CENT, 6, RoundingMode.HALF_UP), annee);
    }

    private static BigDecimal franc(BigDecimal montant) {
        return montant.setScale(0, RoundingMode.HALF_UP);
    }
}
