package com.jumpy.tech.gestionstock.gestiondestock.paie;

import com.jumpy.tech.gestionstock.gestiondestock.config.security.Cloisonnement;
import com.jumpy.tech.gestionstock.gestiondestock.config.security.service.UserDetailsImpl;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Entreprise;

import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.BulletinDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.BulletinResumeDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.CotisationDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.ElementsDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.HeuresSupDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.LigneDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.PeriodeDetailDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.PeriodeDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.PrimeDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.VersementDto;
import com.jumpy.tech.gestionstock.gestiondestock.promotion.Calendrier;
import com.jumpy.tech.gestionstock.gestiondestock.repository.BulletinPaieRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.CongeEmployeRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.ContratEmployeRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.EmployeRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.PeriodePaieRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.RemunerationRepository;
import com.jumpy.tech.gestionstock.gestiondestock.rh.CongeEmploye;
import com.jumpy.tech.gestionstock.gestiondestock.rh.ContratEmploye;
import com.jumpy.tech.gestionstock.gestiondestock.rh.Employe;
import com.jumpy.tech.gestionstock.gestiondestock.rh.JoursOuvrables;
import com.jumpy.tech.gestionstock.gestiondestock.rh.OptionRh;
import com.jumpy.tech.gestionstock.gestiondestock.rh.Personnel;
import com.jumpy.tech.gestionstock.gestiondestock.rh.SoldeConges;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * La paie du mois : un brouillon qu'on recalcule autant qu'on veut, puis une validation qui le fige.
 *
 * Aucun argent ne part d'ici. Le commerce verse lui-meme, et note comment.
 */
@Service
public class Paies {

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    /** Les sommes a declarer, dans l'ordre ou on les lit : organisme, code de la ligne, libelle. */
    private static final String[][] DECLARATIONS = {
            {"CNPS", "PENSION", "Pension vieillesse"},
            {"CNPS", "FAMILLE", "Prestations familiales"},
            {"CNPS", "RISQUE", "Accidents du travail"},
            {"Impôts", "IRPP", "IRPP"},
            {"Impôts", "CAC", "Centimes additionnels communaux"},
            {"Impôts", "CFC", "Crédit foncier"},
            {"Impôts", "FNE", "Fonds national de l'emploi"},
            {"Impôts", "RAV", "Redevance audiovisuelle"},
            {"Impôts", "TDL", "Taxe de développement local"},
    };

    private final OptionRh option;
    private final EmployeRepository employes;
    private final ContratEmployeRepository contrats;
    private final CongeEmployeRepository conges;
    private final RemunerationRepository remunerations;
    private final PeriodePaieRepository periodes;
    private final BulletinPaieRepository bulletins;
    private final Salaires salaires;
    private final Baremes baremes;
    private final Calendrier calendrier;
    private final Cloisonnement cloisonnement;

    public Paies(OptionRh option, EmployeRepository employes, ContratEmployeRepository contrats,
                 CongeEmployeRepository conges, RemunerationRepository remunerations, PeriodePaieRepository periodes,
                 BulletinPaieRepository bulletins, Salaires salaires, Baremes baremes, Calendrier calendrier,
                 Cloisonnement cloisonnement) {
        this.option = option;
        this.employes = employes;
        this.contrats = contrats;
        this.conges = conges;
        this.remunerations = remunerations;
        this.periodes = periodes;
        this.bulletins = bulletins;
        this.salaires = salaires;
        this.baremes = baremes;
        this.calendrier = calendrier;
        this.cloisonnement = cloisonnement;
    }

    // --- Lire ---------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<PeriodeDto> lister() {
        List<PeriodePaie> toutes = periodes.findAllByIdEntrepriseOrderByMoisDesc(option.exiger().getId());
        Map<Long, List<BulletinPaie>> par = bulletins.findAllByIdPeriodeIn(toutes.stream().map(PeriodePaie::getId).toList())
                .stream().collect(Collectors.groupingBy(BulletinPaie::getIdPeriode));
        return toutes.stream().map(p -> resumer(p, par.getOrDefault(p.getId(), List.of()))).toList();
    }

    @Transactional(readOnly = true)
    public PeriodeDetailDto ouvrir(Long id) {
        Entreprise entreprise = option.exiger();
        return detailler(entreprise, periode(entreprise, id));
    }

    @Transactional(readOnly = true)
    public BulletinDto bulletin(Long id) {
        BulletinPaie b = bulletin(option.exiger(), id);
        return decrire(b, periodes.findById(b.getIdPeriode()).orElseThrow());
    }

    /** Les bulletins d'un mois avec leurs lignes, pour le classeur et l'impression en serie. */
    @Transactional(readOnly = true)
    public List<BulletinDto> bulletins(Long idPeriode) {
        PeriodePaie p = periode(option.exiger(), idPeriode);
        return bulletins.findAllByIdPeriodeOrderByNomAsc(idPeriode).stream().map(b -> decrire(b, p)).toList();
    }

    // --- Le brouillon -------------------------------------------------------------------------

    @Transactional
    public PeriodeDetailDto preparer(String mois) {
        Entreprise entreprise = option.exiger();
        LocalDate premier;
        try {
            premier = YearMonth.parse(mois == null ? "" : mois).atDay(1);
        } catch (DateTimeParseException e) {
            throw Salaires.invalide("Le mois est illisible", "Attendu : 2026-12");
        }
        if (premier.isAfter(calendrier.aujourdhui())) {
            throw Salaires.invalide("Ce mois n'a pas commencé", "La paie se prépare pour le mois en cours ou un mois passé");
        }
        List<PeriodePaie> toutes = periodes.findAllByIdEntrepriseOrderByMoisDesc(entreprise.getId());
        for (PeriodePaie p : toutes) {
            if (p.getMois().equals(premier)) {
                throw Salaires.invalide("La paie de ce mois existe déjà", "Ouvrez-la dans la liste");
            }
            if (p.getStatut() == StatutPeriode.BROUILLON) {
                throw Salaires.invalide("Une autre paie est en brouillon", "Validez-la ou supprimez-la d'abord");
            }
            if (p.getMois().isAfter(premier)) {
                throw Salaires.invalide("Un mois plus récent est déjà payé", "Les paies se font dans l'ordre des mois");
            }
        }
        PeriodePaie p = new PeriodePaie();
        p.setIdEntreprise(entreprise.getId());
        p.setMois(premier);
        p.setStatut(StatutPeriode.BROUILLON);
        periodes.saveAndFlush(p);
        calculer(entreprise, p);
        return detailler(entreprise, p);
    }

    /** Reprend les dossiers, les salaires, les absences et les avances tels qu'ils sont maintenant. */
    @Transactional
    public PeriodeDetailDto recalculer(Long id) {
        Entreprise entreprise = option.exiger();
        PeriodePaie p = brouillon(entreprise, id);
        calculer(entreprise, p);
        return detailler(entreprise, p);
    }

    @Transactional
    public void supprimer(Long id) {
        PeriodePaie p = brouillon(option.exiger(), id);
        bulletins.deleteAll(bulletins.findAllByIdPeriodeOrderByNomAsc(id));
        bulletins.flush();
        periodes.delete(p);
    }

    /** Les heures supplementaires et les primes propres a ce mois. */
    @Transactional
    public BulletinDto saisir(Long idBulletin, ElementsDto d) {
        Entreprise entreprise = option.exiger();
        BulletinPaie b = bulletin(entreprise, idBulletin);
        PeriodePaie p = brouillon(entreprise, b.getIdPeriode());
        List<String> erreurs = new ArrayList<>();
        HeuresSupDto h = d.heuresSup() == null ? new HeuresSupDto(null, null, null, null, null) : d.heuresSup();
        for (BigDecimal heures : new BigDecimal[]{h.jour1(), h.jour2(), h.jour3(), h.dimanche(), h.nuit()}) {
            if (heures != null && (heures.signum() < 0 || heures.compareTo(BigDecimal.valueOf(100)) > 0
                    || heures.stripTrailingZeros().scale() > 1)) {
                erreurs.add("Les heures supplémentaires vont de 0 à 100, à la demi-heure près");
                break;
            }
        }
        List<PrimePaie> primes = Salaires.primes(d.primes(), erreurs);
        Salaires.refuser("La saisie est incomplète", erreurs);
        b.setHsJour1(ouZero(h.jour1()));
        b.setHsJour2(ouZero(h.jour2()));
        b.setHsJour3(ouZero(h.jour3()));
        b.setHsDimanche(ouZero(h.dimanche()));
        b.setHsNuit(ouZero(h.nuit()));
        b.getPrimesDuMois().clear();
        b.getPrimesDuMois().addAll(primes);
        bulletins.saveAndFlush(b);
        calculer(entreprise, p);
        return decrire(bulletin(entreprise, idBulletin), p);
    }

    // --- Valider ------------------------------------------------------------------------------

    @Transactional
    public PeriodeDetailDto valider(Long id) {
        Entreprise entreprise = option.exiger();
        PeriodePaie p = brouillon(entreprise, id);
        Map<Long, BigDecimal> lus = nets(id);
        if (lus.isEmpty()) {
            throw Salaires.invalide("Cette paie est vide", "Saisissez le salaire d'au moins un employé");
        }
        // On ne fige que ce qui a ete lu : si un dossier a change depuis, l'ecran d'abord se met a jour.
        calculer(entreprise, p);
        if (!lus.equals(nets(id))) {
            throw Salaires.invalide("Un dossier, un salaire ou une absence a changé depuis le dernier calcul",
                    "Recalculez la paie, relisez-la, puis validez");
        }
        p.setStatut(StatutPeriode.VALIDEE);
        p.setValideeLe(Instant.now());
        p.setValideePar(qui());
        periodes.saveAndFlush(p);
        return detailler(entreprise, p);
    }

    /** Repasse en brouillon une paie validee par erreur, tant que rien n'est verse ni paye apres elle. */
    @Transactional
    public PeriodeDetailDto rouvrir(Long id) {
        Entreprise entreprise = option.exiger();
        PeriodePaie p = verrouiller(entreprise, id);
        if (p.getStatut() != StatutPeriode.VALIDEE) {
            throw Salaires.invalide("Cette paie est déjà en brouillon", "Il n'y a rien à rouvrir");
        }
        if (bulletins.findAllByIdPeriodeOrderByNomAsc(id).stream().anyMatch(b -> b.getVerseLe() != null)) {
            throw Salaires.invalide("Un salaire de ce mois est déjà versé", "Retirez d'abord le versement noté");
        }
        if (periodes.existsByIdEntrepriseAndMoisAfter(entreprise.getId(), p.getMois())) {
            throw Salaires.invalide("Une paie plus récente existe", "Corrigez l'écart par une prime ou une retenue du mois suivant");
        }
        p.setStatut(StatutPeriode.BROUILLON);
        p.setValideeLe(null);
        p.setValideePar(null);
        periodes.saveAndFlush(p);
        return detailler(entreprise, p);
    }

    // --- Les versements -----------------------------------------------------------------------

    @Transactional
    public PeriodeDetailDto verser(Long idBulletin, VersementDto d) {
        Entreprise entreprise = option.exiger();
        BulletinPaie b = bulletin(entreprise, idBulletin);
        PeriodePaie p = validee(entreprise, b.getIdPeriode());
        noter(b, p, d);
        bulletins.saveAndFlush(b);
        return detailler(entreprise, p);
    }

    /** Note le meme versement pour tous ceux qui n'ont pas encore ete payes. */
    @Transactional
    public PeriodeDetailDto verserTout(Long idPeriode, VersementDto d) {
        Entreprise entreprise = option.exiger();
        PeriodePaie p = validee(entreprise, idPeriode);
        for (BulletinPaie b : bulletins.findAllByIdPeriodeOrderByNomAsc(idPeriode)) {
            if (b.getVerseLe() == null) {
                noter(b, p, d);
                bulletins.save(b);
            }
        }
        bulletins.flush();
        return detailler(entreprise, p);
    }

    @Transactional
    public PeriodeDetailDto retirerVersement(Long idBulletin) {
        Entreprise entreprise = option.exiger();
        BulletinPaie b = bulletin(entreprise, idBulletin);
        PeriodePaie p = validee(entreprise, b.getIdPeriode());
        b.setVerseLe(null);
        b.setVerseMoyen(null);
        b.setVerseReference(null);
        b.setVersePar(null);
        bulletins.saveAndFlush(b);
        return detailler(entreprise, p);
    }

    private void noter(BulletinPaie b, PeriodePaie p, VersementDto d) {
        if (d.moyen() == null || d.date() == null || d.date().isAfter(calendrier.aujourdhui()) || d.date().isBefore(p.getMois())) {
            throw Salaires.invalide("Le versement est incomplet",
                    "Indiquez le moyen, et une date entre le début du mois payé et aujourd'hui");
        }
        b.setVerseLe(d.date());
        b.setVerseMoyen(d.moyen());
        b.setVerseReference(Salaires.propre(d.reference(), 100));
        b.setVersePar(qui());
    }

    // --- Le calcul ----------------------------------------------------------------------------

    private void calculer(Entreprise entreprise, PeriodePaie p) {
        LocalDate fin = p.finDuMois();
        Bareme bareme = baremes.au(fin);
        ReglagesPaie reglages = salaires.reglagesDe(entreprise.getId());
        Map<Long, BulletinPaie> existants = bulletins.findAllByIdPeriodeOrderByNomAsc(p.getId()).stream()
                .collect(Collectors.toMap(BulletinPaie::getIdEmploye, Function.identity()));

        // Les reprises de ce brouillon ne comptent pas dans ce qui a deja ete rendu : on les retire
        // avant de lire le reste des avances, et le calcul les refait.
        existants.values().forEach(b -> b.getReprises().clear());
        bulletins.saveAllAndFlush(existants.values());

        List<Employe> presents = presents(entreprise, p);
        List<Long> ids = presents.stream().map(Employe::getId).toList();
        Map<Long, Remuneration> payes = remunerationsAu(fin, ids);
        Map<Long, List<ContratEmploye>> sesContrats = contrats.findAllByIdEmployeInOrderByDebutDesc(ids).stream()
                .collect(Collectors.groupingBy(ContratEmploye::getIdEmploye));
        Map<Long, List<CongeEmploye>> sesConges = conges.findAllByIdEmployeInAndAnnuleFalseOrderByDebutDesc(ids).stream()
                .collect(Collectors.groupingBy(CongeEmploye::getIdEmploye));

        List<BulletinPaie> faits = new ArrayList<>();
        for (Employe e : presents) {
            Remuneration r = payes.get(e.getId());
            if (r == null) {
                continue;
            }
            BulletinPaie b = existants.remove(e.getId());
            if (b == null) {
                b = new BulletinPaie();
                b.setIdPeriode(p.getId());
                b.setIdEmploye(e.getId());
            }
            List<CongeEmploye> absences = sesConges.getOrDefault(e.getId(), List.of());
            ContratEmploye contrat = Personnel.contratAu(fin, sesContrats.getOrDefault(e.getId(), List.of()));
            remplir(b, p, e, r, contrat, absences, reglages, bareme);
            faits.add(b);
        }
        // Ceux qui n'ont plus rien a faire dans ce mois : partis avant, ou sans salaire.
        bulletins.deleteAll(existants.values());
        bulletins.saveAllAndFlush(faits);
    }

    /** Au dernier jour du mois. Celle du salarie handicape l'emporte : elle couvre aussi la part patronale. */
    private static CalculPaie.Dispense dispense(Employe e, LocalDate fin) {
        return e.dispenseHandicap(fin) ? CalculPaie.Dispense.HANDICAP
                : e.dispensePremierEmploi(fin) ? CalculPaie.Dispense.PREMIER_EMPLOI : CalculPaie.Dispense.AUCUNE;
    }

    private void remplir(BulletinPaie b, PeriodePaie p, Employe e, Remuneration r, ContratEmploye contrat,
                         List<CongeEmploye> absences, ReglagesPaie reglages, Bareme bareme) {
        LocalDate debut = p.getMois();
        LocalDate fin = p.finDuMois();
        LocalDate du = e.getEmbauche().isAfter(debut) ? e.getEmbauche() : debut;
        LocalDate au = e.getSortie() != null && e.getSortie().isBefore(fin) ? e.getSortie() : fin;
        BigDecimal ouvrables = BigDecimal.valueOf(JoursOuvrables.entre(debut, fin));
        BigDecimal payes = BigDecimal.valueOf(JoursOuvrables.entre(du, au));
        for (CongeEmploye c : absences) {
            if (!c.isPaye()) {
                payes = payes.subtract(c.joursEntre(du, au));
            }
        }
        payes = payes.max(ZERO);
        BigDecimal heures = contrat == null ? BigDecimal.valueOf(40) : contrat.getHeuresHebdo();

        List<CalculPaie.ARendre> aRendre = salaires.avancesDe(List.of(e.getId())).stream()
                .filter(a -> a.reste().signum() > 0 && !a.verseeLe().isAfter(fin))
                .map(a -> new CalculPaie.ARendre(a.id(), a.type(), a.reste(), a.mensualite())).toList();
        CalculPaie.Resultat calcul = CalculPaie.calculer(new CalculPaie.Entree(r.getSalaireBase(), heures,
                e.anciennete(fin), reglages.isPrimeAnciennete(),
                r.getPrimes().stream().map(PrimePaie::pourLeCalcul).toList(),
                b.getPrimesDuMois().stream().map(PrimePaie::pourLeCalcul).toList(), r.getTransport(),
                new CalculPaie.Avantages(r.isLogement(), r.isElectricite(), r.isEau(), r.isNourriture(),
                        r.getDomestiques(), r.getVehicules(), r.isTelephone(), r.isCarburant(),
                        r.isGardiennage(), r.isInternet()),
                ouvrables, payes,
                new CalculPaie.HeuresSup(b.getHsJour1(), b.getHsJour2(), b.getHsJour3(), b.getHsDimanche(), b.getHsNuit()),
                reglages.getRegimeCnps(), reglages.getGroupeRisque(), aRendre, dispense(e, fin)), bareme, fin.getYear());

        b.setMatricule(e.getMatricule());
        b.setNom(e.nomComplet());
        b.setPoste(contrat == null ? null : contrat.getPoste());
        b.setCategorie(contrat == null ? null : categorie(contrat));
        b.setNumeroCnps(e.getNumeroCnps());
        b.setNiu(e.getNiu());
        b.setNumeroEmployeur(reglages.getNumeroEmployeur());
        b.setEmbauche(e.getEmbauche());
        b.setHeuresHebdo(heures);
        b.setJoursOuvrables(ouvrables);
        b.setJoursPayes(payes);
        b.setSoldeConges(SoldeConges.au(fin, e, absences, reglages.getJoursCongeParMois()).solde());
        b.setSalaireBase(r.getSalaireBase());
        b.setBrut(calcul.brut());
        b.setBrutTaxable(calcul.brutTaxable());
        b.setBaseCnps(calcul.baseCnps());
        b.setRetenues(calcul.retenues());
        b.setChargesPatronales(calcul.chargesPatronales());
        b.setAvances(calcul.avances());
        b.setNetAPayer(calcul.netAPayer());
        b.getLignes().clear();
        calcul.lignes().forEach(l -> b.getLignes().add(new LigneBulletin(l.code(), l.libelle(), l.base(), l.taux(),
                l.gain(), l.retenue(), l.tauxPatronal(), l.chargePatronale())));
        b.getReprises().clear();
        calcul.reprises().forEach(x -> b.getReprises().add(new RepriseAvance(x.idAvance(), x.montant())));
    }

    private static String categorie(ContratEmploye c) {
        return c.getCategorie() == null ? null : c.getEchelon() == null ? c.getCategorie() : c.getCategorie() + " " + c.getEchelon();
    }

    private List<Employe> presents(Entreprise entreprise, PeriodePaie p) {
        return employes.findAllByIdEntrepriseOrderByNomAscPrenomsAsc(entreprise.getId()).stream()
                .filter(e -> e.present(p.getMois(), p.finDuMois())).toList();
    }

    /** La remuneration en vigueur a cette date, employe par employe. */
    private Map<Long, Remuneration> remunerationsAu(LocalDate jour, List<Long> ids) {
        Map<Long, Remuneration> par = new HashMap<>();
        for (Remuneration r : remunerations.findAllByIdEmployeInOrderByEffetLeDesc(ids)) {
            if (!r.getEffetLe().isAfter(jour)) {
                par.putIfAbsent(r.getIdEmploye(), r);
            }
        }
        return par;
    }

    // --- Decrire ------------------------------------------------------------------------------

    private PeriodeDetailDto detailler(Entreprise entreprise, PeriodePaie p) {
        List<BulletinPaie> liste = bulletins.findAllByIdPeriodeOrderByNomAsc(p.getId());
        List<String> sansSalaire = List.of();
        if (p.getStatut() == StatutPeriode.BROUILLON) {
            List<Employe> presents = presents(entreprise, p);
            Map<Long, Remuneration> payes = remunerationsAu(p.finDuMois(), presents.stream().map(Employe::getId).toList());
            sansSalaire = presents.stream().filter(e -> !payes.containsKey(e.getId())).map(Employe::nomComplet).toList();
        }
        // Le mois se declare et se paie au plus tard le 15 du mois suivant.
        return new PeriodeDetailDto(resumer(p, liste), liste.stream().map(b -> BulletinResumeDto.de(b, p)).toList(),
                cotisations(liste), p.getMois().plusMonths(1).withDayOfMonth(15), sansSalaire);
    }

    static List<CotisationDto> cotisations(List<BulletinPaie> liste) {
        List<CotisationDto> sommes = new ArrayList<>();
        for (String[] d : DECLARATIONS) {
            BigDecimal salarie = ZERO;
            BigDecimal employeur = ZERO;
            for (BulletinPaie b : liste) {
                for (LigneBulletin l : b.getLignes()) {
                    if (l.getCode().equals(d[1])) {
                        salarie = salarie.add(ouZero(l.getRetenue()));
                        employeur = employeur.add(ouZero(l.getChargePatronale()));
                    }
                }
            }
            sommes.add(new CotisationDto(d[0], d[1], d[2], salarie, employeur, salarie.add(employeur)));
        }
        return sommes;
    }

    private static PeriodeDto resumer(PeriodePaie p, List<BulletinPaie> liste) {
        BigDecimal brut = somme(liste, BulletinPaie::getBrut);
        return new PeriodeDto(p.getId(), p.getMois(), p.getStatut(), p.getValideeLe(), p.getValideePar(), liste.size(), brut,
                somme(liste, BulletinPaie::getNetAPayer), brut.add(somme(liste, BulletinPaie::getChargesPatronales)),
                (int) liste.stream().filter(b -> b.getVerseLe() != null).count());
    }

    private static BulletinDto decrire(BulletinPaie b, PeriodePaie p) {
        return new BulletinDto(BulletinResumeDto.de(b, p), b.getCategorie(), b.getNumeroCnps(), b.getNiu(),
                b.getNumeroEmployeur(), b.getEmbauche(), b.getHeuresHebdo(), b.getJoursOuvrables(), b.getJoursPayes(),
                b.getSoldeConges(), b.getSalaireBase(), b.getBrutTaxable(), b.getBaseCnps(),
                new HeuresSupDto(b.getHsJour1(), b.getHsJour2(), b.getHsJour3(), b.getHsDimanche(), b.getHsNuit()),
                b.getPrimesDuMois().stream().map(PrimeDto::de).toList(),
                b.getLignes().stream().map(l -> new LigneDto(l.getCode(), l.getLibelle(), l.getBase(), l.getTaux(),
                        l.getGain(), l.getRetenue(), l.getTauxPatronal(), l.getChargePatronale())).toList());
    }

    private static BigDecimal somme(List<BulletinPaie> liste, Function<BulletinPaie, BigDecimal> quoi) {
        return liste.stream().map(quoi).reduce(ZERO, BigDecimal::add);
    }

    private static BigDecimal ouZero(BigDecimal n) {
        return n == null ? ZERO : n;
    }

    /** Les nets de chacun, comparables d'un calcul a l'autre. */
    private Map<Long, BigDecimal> nets(Long idPeriode) {
        return bulletins.findAllByIdPeriodeOrderByNomAsc(idPeriode).stream().collect(Collectors.toMap(
                BulletinPaie::getIdEmploye, b -> b.getNetAPayer().add(b.getChargesPatronales()).stripTrailingZeros()));
    }

    // --- Retrouver ----------------------------------------------------------------------------

    private PeriodePaie periode(Entreprise entreprise, Long id) {
        return periodes.findByIdAndIdEntreprise(id, entreprise.getId()).orElseThrow(() -> Salaires.introuvable("paie", id));
    }

    private PeriodePaie verrouiller(Entreprise entreprise, Long id) {
        return periodes.verrouiller(id, entreprise.getId()).orElseThrow(() -> Salaires.introuvable("paie", id));
    }

    private PeriodePaie brouillon(Entreprise entreprise, Long id) {
        PeriodePaie p = verrouiller(entreprise, id);
        if (p.getStatut() != StatutPeriode.BROUILLON) {
            throw Salaires.invalide("Cette paie est validée", "Ses bulletins ne changent plus");
        }
        return p;
    }

    private PeriodePaie validee(Entreprise entreprise, Long id) {
        PeriodePaie p = verrouiller(entreprise, id);
        if (p.getStatut() != StatutPeriode.VALIDEE) {
            throw Salaires.invalide("Cette paie est encore en brouillon", "Validez-la avant de noter les versements");
        }
        return p;
    }

    private BulletinPaie bulletin(Entreprise entreprise, Long id) {
        return bulletins.findById(id)
                .filter(b -> periodes.findByIdAndIdEntreprise(b.getIdPeriode(), entreprise.getId()).isPresent())
                .orElseThrow(() -> Salaires.introuvable("bulletin", id));
    }

    private String qui() {
        return cloisonnement.estAuthentifie() && SecurityContextHolder.getContext().getAuthentication()
                .getPrincipal() instanceof UserDetailsImpl u ? u.getUsername() : null;
    }
}
