package com.jumpy.tech.gestionstock.gestiondestock.paie;

import com.jumpy.tech.gestionstock.gestiondestock.entities.Entreprise;
import com.jumpy.tech.gestionstock.gestiondestock.exception.EntityNotFoundException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.ErrorCodes;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.AvanceDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.BulletinResumeDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.PrimeDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.ReglagesDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.RemunerationDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.SalaireEmployeDto;
import com.jumpy.tech.gestionstock.gestiondestock.promotion.Calendrier;
import com.jumpy.tech.gestionstock.gestiondestock.repository.AvanceSalaireRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.BulletinPaieRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.EmployeRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.PeriodePaieRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.ReglagesPaieRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.RemunerationRepository;
import com.jumpy.tech.gestionstock.gestiondestock.rh.Employe;
import com.jumpy.tech.gestionstock.gestiondestock.rh.OptionRh;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Ce que gagne chacun, ce qu'on lui a avance, et les reglages de paie du commerce. */
@Service
public class Salaires {

    static final BigDecimal MONTANT_MAX = new BigDecimal("100000000");

    private final OptionRh option;
    private final EmployeRepository employes;
    private final RemunerationRepository remunerations;
    private final AvanceSalaireRepository avances;
    private final BulletinPaieRepository bulletins;
    private final PeriodePaieRepository periodes;
    private final ReglagesPaieRepository reglages;
    private final Baremes baremes;
    private final Calendrier calendrier;

    public Salaires(OptionRh option, EmployeRepository employes, RemunerationRepository remunerations,
                    AvanceSalaireRepository avances, BulletinPaieRepository bulletins, PeriodePaieRepository periodes,
                    ReglagesPaieRepository reglages, Baremes baremes, Calendrier calendrier) {
        this.option = option;
        this.employes = employes;
        this.remunerations = remunerations;
        this.avances = avances;
        this.bulletins = bulletins;
        this.periodes = periodes;
        this.reglages = reglages;
        this.baremes = baremes;
        this.calendrier = calendrier;
    }

    // --- Les reglages -------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public ReglagesDto reglages() {
        return decrire(reglagesDe(option.exiger().getId()));
    }

    @Transactional
    public ReglagesDto regler(ReglagesDto d) {
        ReglagesPaie r = reglagesDe(option.exiger().getId());
        if (d.regimeCnps() == null || d.groupeRisque() == null || d.primeAnciennete() == null
                || d.joursCongeParMois() == null || d.joursCongeParMois().compareTo(ReglagesPaie.CONGE_LEGAL) < 0
                || d.joursCongeParMois().compareTo(BigDecimal.valueOf(5)) > 0) {
            throw invalide("Les réglages sont incomplets", "Les congés vont de 1,5 jour par mois, le minimum légal, à 5");
        }
        r.setNumeroEmployeur(propre(d.numeroEmployeur(), 30));
        r.setRegimeCnps(d.regimeCnps());
        r.setGroupeRisque(d.groupeRisque());
        r.setJoursCongeParMois(d.joursCongeParMois());
        r.setPrimeAnciennete(d.primeAnciennete());
        return decrire(reglages.save(r));
    }

    ReglagesPaie reglagesDe(Long idEntreprise) {
        return reglages.findByIdEntreprise(idEntreprise).orElseGet(() -> {
            ReglagesPaie r = new ReglagesPaie();
            r.setIdEntreprise(idEntreprise);
            return r;
        });
    }

    // --- Un employe ---------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public SalaireEmployeDto lire(Long idEmploye) {
        Entreprise entreprise = option.exiger();
        Employe e = employe(entreprise, idEmploye);
        Map<Long, PeriodePaie> parId = periodes.findAllByIdEntrepriseOrderByMoisDesc(entreprise.getId()).stream()
                .collect(Collectors.toMap(PeriodePaie::getId, p -> p));
        List<BulletinResumeDto> siens = bulletins.findAllByIdEmployeOrderByIdDesc(idEmploye).stream()
                .filter(b -> parId.containsKey(b.getIdPeriode()))
                .map(b -> BulletinResumeDto.de(b, parId.get(b.getIdPeriode())))
                .sorted((a, b) -> b.mois().compareTo(a.mois())).toList();
        return new SalaireEmployeDto(idEmploye, e.nomComplet(),
                remunerations.findAllByIdEmployeInOrderByEffetLeDesc(List.of(idEmploye)).stream().map(RemunerationDto::de).toList(),
                avancesDe(List.of(idEmploye)), siens, baremes.au(calendrier.aujourdhui()).smig());
    }

    /** Fixe le salaire a partir d'un mois ; pour un mois deja saisi, le corrige. */
    @Transactional
    public SalaireEmployeDto remunerer(Long idEmploye, RemunerationDto d) {
        Entreprise entreprise = option.exiger();
        Employe e = employe(entreprise, idEmploye);
        List<String> erreurs = new ArrayList<>();
        LocalDate effet = d.effetLe() == null ? null : d.effetLe().withDayOfMonth(1);
        if (effet == null) {
            erreurs.add("Indiquez le mois à partir duquel ce salaire s'applique");
        } else if (effet.isBefore(e.getEmbauche().withDayOfMonth(1))) {
            erreurs.add("Ce mois précède l'embauche");
        }
        if (!montant(d.salaireBase()) || d.salaireBase().signum() == 0) {
            erreurs.add("Le salaire de base doit être un montant en francs entiers");
        }
        if (d.transport() != null && !montant(d.transport())) {
            erreurs.add("L'indemnité de transport doit être un montant en francs entiers");
        }
        if (d.domestiques() < 0 || d.domestiques() > 9 || d.vehicules() < 0 || d.vehicules() > 9) {
            erreurs.add("Le nombre de domestiques ou de véhicules n'est pas vraisemblable");
        }
        List<PrimePaie> primes = primes(d.primes(), erreurs);
        refuser("La rémunération est incomplète", erreurs);
        exigerPaieOuverte(entreprise, effet);

        Remuneration r = remunerations.findAllByIdEmployeInOrderByEffetLeDesc(List.of(idEmploye)).stream()
                .filter(x -> x.getEffetLe().equals(effet)).findFirst().orElseGet(Remuneration::new);
        r.setIdEmploye(idEmploye);
        r.setEffetLe(effet);
        r.setSalaireBase(d.salaireBase());
        r.setTransport(d.transport() == null ? BigDecimal.ZERO : d.transport());
        r.setLogement(d.logement());
        r.setElectricite(d.electricite());
        r.setEau(d.eau());
        r.setNourriture(d.nourriture());
        r.setTelephone(d.telephone());
        r.setCarburant(d.carburant());
        r.setGardiennage(d.gardiennage());
        r.setInternet(d.internet());
        r.setDomestiques(d.domestiques());
        r.setVehicules(d.vehicules());
        r.getPrimes().clear();
        r.getPrimes().addAll(primes);
        remunerations.saveAndFlush(r);
        return lire(idEmploye);
    }

    @Transactional
    public SalaireEmployeDto retirerRemuneration(Long idEmploye, Long id) {
        Entreprise entreprise = option.exiger();
        employe(entreprise, idEmploye);
        Remuneration r = remunerations.findById(id).filter(x -> x.getIdEmploye().equals(idEmploye))
                .orElseThrow(() -> introuvable("salaire", id));
        exigerPaieOuverte(entreprise, r.getEffetLe());
        remunerations.delete(r);
        remunerations.flush();
        return lire(idEmploye);
    }

    // --- Les avances --------------------------------------------------------------------------

    @Transactional
    public SalaireEmployeDto avancer(Long idEmploye, AvanceDto d) {
        Entreprise entreprise = option.exiger();
        Employe e = employe(entreprise, idEmploye);
        List<String> erreurs = new ArrayList<>();
        if (d.type() == null || d.moyen() == null) {
            erreurs.add("Indiquez s'il s'agit d'un acompte ou d'une avance, et comment il a été versé");
        }
        if (d.verseeLe() == null || d.verseeLe().isAfter(calendrier.aujourdhui()) || d.verseeLe().isBefore(e.getEmbauche())) {
            erreurs.add("La date de versement doit se situer entre l'embauche et aujourd'hui");
        }
        if (!montant(d.montant()) || d.montant().signum() == 0) {
            erreurs.add("Le montant doit être en francs entiers");
        } else if (d.type() == TypeAvance.AVANCE && d.mensualite() != null
                && (!montant(d.mensualite()) || d.mensualite().signum() == 0 || d.mensualite().compareTo(d.montant()) > 0)) {
            erreurs.add("La retenue mensuelle doit être comprise entre 1 F et le montant avancé");
        }
        refuser("L'avance est incomplète", erreurs);
        AvanceSalaire a = new AvanceSalaire();
        a.setIdEmploye(idEmploye);
        a.setType(d.type());
        a.setVerseeLe(d.verseeLe());
        a.setMontant(d.montant());
        // Un acompte se reprend toujours en entier : il paie un travail deja fait.
        a.setMensualite(d.type() == TypeAvance.ACOMPTE || d.mensualite() == null ? d.montant() : d.mensualite());
        a.setMoyen(d.moyen());
        a.setMotif(propre(d.motif(), 300));
        avances.saveAndFlush(a);
        return lire(idEmploye);
    }

    /** Retire une avance saisie par erreur, tant qu'aucun bulletin n'en a rien repris. */
    @Transactional
    public SalaireEmployeDto annulerAvance(Long id) {
        Entreprise entreprise = option.exiger();
        AvanceSalaire a = avances.findById(id).filter(x -> !x.isAnnulee()
                        && employes.findByIdAndIdEntreprise(x.getIdEmploye(), entreprise.getId()).isPresent())
                .orElseThrow(() -> introuvable("avance", id));
        if (reprises(List.of(a.getIdEmploye())).containsKey(id)) {
            throw invalide("Un bulletin a déjà repris une partie de cette avance",
                    "Supprimez le brouillon de paie, ou laissez l'avance se rembourser");
        }
        a.setAnnulee(true);
        avances.saveAndFlush(a);
        return lire(a.getIdEmploye());
    }

    /** Les avances en cours et rendues, avec ce qu'il en reste. */
    List<AvanceDto> avancesDe(List<Long> idEmployes) {
        Map<Long, BigDecimal> repris = reprises(idEmployes);
        return avances.findAllByIdEmployeInAndAnnuleeFalseOrderByVerseeLeAscIdAsc(idEmployes).stream()
                .map(a -> new AvanceDto(a.getId(), a.getType(), a.getVerseeLe(), a.getMontant(), a.getMensualite(),
                        a.getMontant().subtract(repris.getOrDefault(a.getId(), BigDecimal.ZERO)), a.getMoyen(), a.getMotif()))
                .toList();
    }

    private Map<Long, BigDecimal> reprises(List<Long> idEmployes) {
        Map<Long, BigDecimal> par = new HashMap<>();
        for (Object[] ligne : avances.reprisesParAvance(idEmployes)) {
            par.put((Long) ligne[0], (BigDecimal) ligne[1]);
        }
        return par;
    }

    // --- Outils -------------------------------------------------------------------------------

    static List<PrimePaie> primes(List<PrimeDto> demandees, List<String> erreurs) {
        List<PrimeDto> liste = demandees == null ? List.of() : demandees;
        if (liste.size() > 20 || liste.stream().anyMatch(p -> !StringUtils.hasText(p.libelle())
                || !montant(p.montant()) || p.montant().signum() == 0)) {
            erreurs.add("Chaque prime demande un nom et un montant en francs entiers");
            return List.of();
        }
        return liste.stream().map(p -> new PrimePaie(propre(p.libelle(), 80), p.montant(), p.imposable(),
                p.imposable() && p.lieeAuTravail())).toList();
    }

    /** Un nombre de francs entiers, positif ou nul, et vraisemblable. */
    static boolean montant(BigDecimal m) {
        return m != null && m.signum() >= 0 && m.stripTrailingZeros().scale() <= 0 && m.compareTo(MONTANT_MAX) <= 0;
    }

    /** Un salaire ne change pas sous un bulletin deja valide. */
    private void exigerPaieOuverte(Entreprise entreprise, LocalDate effet) {
        if (periodes.existsByIdEntrepriseAndStatutAndMoisBetween(entreprise.getId(), StatutPeriode.VALIDEE, effet, effet.plusYears(50))) {
            throw invalide("Une paie est déjà validée depuis ce mois",
                    "Faites partir ce salaire du mois suivant, ou rouvrez la paie");
        }
    }

    private Employe employe(Entreprise entreprise, Long id) {
        return employes.findByIdAndIdEntreprise(id, entreprise.getId()).orElseThrow(() -> new EntityNotFoundException(
                "Aucun employé avec l'identifiant " + id + " n'a été trouvé", ErrorCodes.EMPLOYE_NOT_FOUND));
    }

    private static ReglagesDto decrire(ReglagesPaie r) {
        return new ReglagesDto(r.getNumeroEmployeur(), r.getRegimeCnps(), r.getGroupeRisque(), r.getJoursCongeParMois(),
                r.isPrimeAnciennete());
    }

    static String propre(String texte, int longueur) {
        if (!StringUtils.hasText(texte)) {
            return null;
        }
        String net = texte.trim();
        return net.length() > longueur ? net.substring(0, longueur) : net;
    }

    static void refuser(String message, List<String> erreurs) {
        if (!erreurs.isEmpty()) {
            throw new InvalidEntityException(message, ErrorCodes.PAIE_NOT_VALID, erreurs);
        }
    }

    static InvalidEntityException invalide(String message, String detail) {
        return new InvalidEntityException(message, ErrorCodes.PAIE_NOT_VALID, List.of(detail));
    }

    static EntityNotFoundException introuvable(String quoi, Long id) {
        return new EntityNotFoundException("Aucun(e) " + quoi + " avec l'identifiant " + id + " n'a été trouvé(e)",
                ErrorCodes.PAIE_NOT_FOUND);
    }
}
