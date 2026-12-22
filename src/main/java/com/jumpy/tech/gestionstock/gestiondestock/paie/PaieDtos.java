package com.jumpy.tech.gestionstock.gestiondestock.paie;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Ce qui entre et sort de l'API de la paie. */
public final class PaieDtos {

    private PaieDtos() {
    }

    public record ReglagesDto(String numeroEmployeur, RegimeCnps regimeCnps, GroupeRisque groupeRisque,
                              BigDecimal joursCongeParMois, Boolean primeAnciennete) {
    }

    public record BaremeDto(LocalDate effetLe, String note, Bareme bareme, List<LocalDate> effets) {
    }

    public record PrimeDto(String libelle, BigDecimal montant, boolean imposable, boolean lieeAuTravail) {
        static PrimeDto de(PrimePaie p) {
            return new PrimeDto(p.getLibelle(), p.getMontant(), p.isImposable(), p.isLieeAuTravail());
        }
    }

    public record RemunerationDto(Long id, LocalDate effetLe, BigDecimal salaireBase, BigDecimal transport,
                                  boolean logement, boolean electricite, boolean eau, boolean nourriture,
                                  int domestiques, int vehicules, boolean telephone, boolean carburant,
                                  boolean gardiennage, boolean internet, List<PrimeDto> primes) {
        static RemunerationDto de(Remuneration r) {
            return new RemunerationDto(r.getId(), r.getEffetLe(), r.getSalaireBase(), r.getTransport(), r.isLogement(),
                    r.isElectricite(), r.isEau(), r.isNourriture(), r.getDomestiques(), r.getVehicules(),
                    r.isTelephone(), r.isCarburant(), r.isGardiennage(), r.isInternet(),
                    r.getPrimes().stream().map(PrimeDto::de).toList());
        }
    }

    /** `mensualite` absente : tout se reprend au prochain bulletin. */
    public record AvanceDto(Long id, TypeAvance type, LocalDate verseeLe, BigDecimal montant, BigDecimal mensualite,
                            BigDecimal reste, MoyenVersement moyen, String motif) {
    }

    public record BulletinResumeDto(Long id, Long idPeriode, LocalDate mois, StatutPeriode statut, Long idEmploye,
                                    String matricule, String nom, String poste, BigDecimal brut, BigDecimal retenues,
                                    BigDecimal chargesPatronales, BigDecimal avances, BigDecimal netAPayer,
                                    LocalDate verseLe, MoyenVersement verseMoyen, String verseReference) {
        static BulletinResumeDto de(BulletinPaie b, PeriodePaie p) {
            return new BulletinResumeDto(b.getId(), p.getId(), p.getMois(), p.getStatut(), b.getIdEmploye(),
                    b.getMatricule(), b.getNom(), b.getPoste(), b.getBrut(), b.getRetenues(), b.getChargesPatronales(),
                    b.getAvances(), b.getNetAPayer(), b.getVerseLe(), b.getVerseMoyen(), b.getVerseReference());
        }
    }

    /** Cote paie, ce qu'on sait d'un employe : son salaire, ses avances, ses bulletins. */
    public record SalaireEmployeDto(Long idEmploye, String nom, List<RemunerationDto> remunerations,
                                    List<AvanceDto> avances, List<BulletinResumeDto> bulletins, BigDecimal smig) {
    }

    public record PeriodeDto(Long id, LocalDate mois, StatutPeriode statut, Instant valideeLe, String valideePar,
                             int bulletins, BigDecimal brut, BigDecimal net, BigDecimal cout, int verses) {
    }

    /** Une somme a declarer, et a qui. */
    public record CotisationDto(String organisme, String code, String libelle, BigDecimal salarie, BigDecimal employeur,
                                BigDecimal total) {
    }

    public record PeriodeDetailDto(PeriodeDto periode, List<BulletinResumeDto> bulletins,
                                   List<CotisationDto> cotisations, LocalDate aDeclarerAvantLe,
                                   /** Ceux qu'on ne peut pas payer : leur salaire n'est pas saisi. */
                                   List<String> sansSalaire) {
    }

    public record HeuresSupDto(BigDecimal jour1, BigDecimal jour2, BigDecimal jour3, BigDecimal dimanche,
                               BigDecimal nuit) {
    }

    public record ElementsDto(HeuresSupDto heuresSup, List<PrimeDto> primes) {
    }

    public record LigneDto(String code, String libelle, BigDecimal base, BigDecimal taux, BigDecimal gain,
                           BigDecimal retenue, BigDecimal tauxPatronal, BigDecimal chargePatronale) {
    }

    public record BulletinDto(BulletinResumeDto resume, String categorie, String numeroCnps, String niu,
                              String numeroEmployeur, LocalDate embauche, BigDecimal heuresHebdo,
                              BigDecimal joursOuvrables, BigDecimal joursPayes, BigDecimal soldeConges,
                              BigDecimal salaireBase, BigDecimal brutTaxable, BigDecimal baseCnps,
                              HeuresSupDto heuresSup, List<PrimeDto> primes, List<LigneDto> lignes) {
    }

    public record MoisDto(String mois) {
    }

    public record VersementDto(LocalDate date, MoyenVersement moyen, String reference) {
    }
}
