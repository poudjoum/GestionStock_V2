package com.jumpy.tech.gestionstock.gestiondestock.rh;

import com.jumpy.tech.gestionstock.gestiondestock.entities.Entreprise;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Site;
import com.jumpy.tech.gestionstock.gestiondestock.exception.EntityNotFoundException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.ErrorCodes;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import com.jumpy.tech.gestionstock.gestiondestock.paie.ReglagesPaie;
import com.jumpy.tech.gestionstock.gestiondestock.paie.StatutPeriode;
import com.jumpy.tech.gestionstock.gestiondestock.promotion.Calendrier;
import com.jumpy.tech.gestionstock.gestiondestock.repository.CongeEmployeRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.ContratEmployeRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.EmployeRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.PeriodePaieRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.ReglagesPaieRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.SiteRepository;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.CongeDto;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.ContratDto;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.DemandeCongeDto;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.DossierDto;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.EmployeDto;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.SortieDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/** Les employes d'un commerce : leur dossier, leurs contrats, leurs conges et absences, leur depart. */
@Service
public class Personnel {

    /** Un CDD ne depasse pas deux ans et ne se renouvelle qu'une fois (Code du travail, article 25). */
    private static final int MOIS_MAX_CDD = 24;
    private static final int JOURS_D_ALERTE = 30;
    private static final BigDecimal HEURES_LEGALES = BigDecimal.valueOf(40);

    private final OptionRh option;
    private final EmployeRepository employes;
    private final ContratEmployeRepository contrats;
    private final CongeEmployeRepository conges;
    private final SiteRepository sites;
    private final ReglagesPaieRepository reglages;
    private final PeriodePaieRepository periodes;
    private final Calendrier calendrier;

    public Personnel(OptionRh option, EmployeRepository employes, ContratEmployeRepository contrats,
                     CongeEmployeRepository conges, SiteRepository sites, ReglagesPaieRepository reglages,
                     PeriodePaieRepository periodes, Calendrier calendrier) {
        this.option = option;
        this.employes = employes;
        this.contrats = contrats;
        this.conges = conges;
        this.sites = sites;
        this.reglages = reglages;
        this.periodes = periodes;
        this.calendrier = calendrier;
    }

    // --- Lire ---------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<EmployeDto> lister(boolean partis) {
        Entreprise entreprise = option.exiger();
        LocalDate aujourdhui = calendrier.aujourdhui();
        List<Employe> trouves = employes.findAllByIdEntrepriseOrderByNomAscPrenomsAsc(entreprise.getId()).stream()
                .filter(e -> partis == (e.getSortie() != null && e.getSortie().isBefore(aujourdhui)))
                .toList();
        return decrire(entreprise, trouves);
    }

    @Transactional(readOnly = true)
    public EmployeDto fiche(Long id) {
        Entreprise entreprise = option.exiger();
        return decrire(entreprise, List.of(employe(entreprise, id))).get(0);
    }

    /** Les absences qui touchent cette periode, la plus proche d'abord. */
    @Transactional(readOnly = true)
    public List<CongeDto> conges(LocalDate debut, LocalDate fin) {
        Entreprise entreprise = option.exiger();
        Map<Long, Employe> parId = employes.findAllByIdEntrepriseOrderByNomAscPrenomsAsc(entreprise.getId()).stream()
                .collect(Collectors.toMap(Employe::getId, e -> e));
        return conges.findAllByIdEmployeInAndAnnuleFalseOrderByDebutDesc(parId.keySet()).stream()
                .filter(c -> !c.getFin().isBefore(debut) && !c.getDebut().isAfter(fin))
                .sorted(Comparator.comparing(CongeEmploye::getDebut))
                .map(c -> decrire(c, parId.get(c.getIdEmploye())))
                .toList();
    }

    // --- Le dossier ---------------------------------------------------------------------------

    @Transactional
    public EmployeDto creer(DossierDto d) {
        Entreprise entreprise = option.exiger();
        Employe e = new Employe();
        e.setIdEntreprise(entreprise.getId());
        remplir(entreprise, e, d);
        if (d.contrat() == null) {
            throw invalide("Le contrat manque", "Indiquez au moins le type de contrat et le poste");
        }
        employes.save(e);
        ContratEmploye contrat = new ContratEmploye();
        contrat.setIdEmploye(e.getId());
        remplir(contrat, d.contrat(), e, List.of());
        contrats.save(contrat);
        return fiche(e.getId());
    }

    @Transactional
    public EmployeDto modifier(Long id, DossierDto d) {
        Entreprise entreprise = option.exiger();
        Employe e = employe(entreprise, id);
        remplir(entreprise, e, d);
        LocalDate premier = contratsDe(id).stream().map(ContratEmploye::getDebut).min(Comparator.naturalOrder()).orElse(null);
        if (premier != null && premier.isBefore(e.getEmbauche())) {
            throw invalide("L'embauche ne peut pas suivre le premier contrat", "Corrigez d'abord le contrat");
        }
        employes.save(e);
        return fiche(id);
    }

    @Transactional
    public EmployeDto ajouterContrat(Long id, ContratDto d) {
        Employe e = employe(option.exiger(), id);
        List<ContratEmploye> avant = contratsDe(id);
        ContratEmploye c = new ContratEmploye();
        c.setIdEmploye(id);
        remplir(c, d, e, avant);
        if (avant.stream().anyMatch(a -> !a.getDebut().isBefore(c.getDebut()))) {
            throw invalide("Ce contrat commence avant le précédent", "Un nouveau contrat suit le contrat en cours");
        }
        contrats.save(c);
        return fiche(id);
    }

    @Transactional
    public EmployeDto corrigerContrat(Long id, Long idContrat, ContratDto d) {
        Employe e = employe(option.exiger(), id);
        List<ContratEmploye> tous = contratsDe(id);
        ContratEmploye c = tous.stream().filter(x -> x.getId().equals(idContrat)).findFirst()
                .orElseThrow(() -> introuvable("contrat", idContrat));
        if (!tous.get(0).getId().equals(idContrat)) {
            throw invalide("Seul le dernier contrat se corrige", "Les précédents font foi de ce qui a été signé");
        }
        List<ContratEmploye> avant = tous.subList(1, tous.size());
        remplir(c, d, e, avant);
        if (!avant.isEmpty() && !avant.get(0).getDebut().isBefore(c.getDebut())) {
            throw invalide("Ce contrat commence avant le précédent", "Un nouveau contrat suit le contrat en cours");
        }
        contrats.save(c);
        return fiche(id);
    }

    @Transactional
    public EmployeDto partir(Long id, SortieDto d) {
        Entreprise entreprise = option.exiger();
        Employe e = employe(entreprise, id);
        if (d.date() == null || d.motif() == null) {
            throw invalide("Le départ est incomplet", "Indiquez le dernier jour travaillé et le motif");
        }
        if (d.date().isBefore(e.getEmbauche())) {
            throw invalide("Le départ ne peut pas précéder l'embauche", "Vérifiez le dernier jour travaillé");
        }
        LocalDate lendemain = d.date().plusDays(1);
        exigerPaieOuverte(entreprise, lendemain, lendemain.plusYears(50));
        e.setSortie(d.date());
        e.setMotifSortie(d.motif());
        employes.save(e);
        return fiche(id);
    }

    /** Defait un depart saisi par erreur, ou annule. */
    @Transactional
    public EmployeDto revenir(Long id) {
        Entreprise entreprise = option.exiger();
        Employe e = employe(entreprise, id);
        if (e.getSortie() != null) {
            LocalDate lendemain = e.getSortie().plusDays(1);
            exigerPaieOuverte(entreprise, lendemain, lendemain.plusYears(50));
        }
        e.setSortie(null);
        e.setMotifSortie(null);
        employes.save(e);
        return fiche(id);
    }

    // --- Les conges et absences ---------------------------------------------------------------

    @Transactional
    public CongeDto absenter(Long idEmploye, DemandeCongeDto d) {
        Entreprise entreprise = option.exiger();
        Employe e = employe(entreprise, idEmploye);
        if (d.type() == null || d.debut() == null || d.fin() == null || d.fin().isBefore(d.debut())) {
            throw invalide("L'absence est incomplète", "Indiquez le type, le premier et le dernier jour");
        }
        if (d.debut().until(d.fin(), ChronoUnit.DAYS) > 730) {
            throw invalide("L'absence est trop longue", "Deux ans au plus par saisie");
        }
        if (d.debut().isBefore(e.getEmbauche()) || (e.getSortie() != null && d.fin().isAfter(e.getSortie()))) {
            throw invalide("L'absence sort de la période d'emploi", "Vérifiez les dates");
        }
        if (d.type() == TypeConge.MATERNITE && e.getSexe() != Sexe.F) {
            throw invalide("Le congé de maternité ne s'applique pas à ce dossier", "Vérifiez le type ou le dossier");
        }
        conges.findAllByIdEmployeInAndAnnuleFalseOrderByDebutDesc(List.of(idEmploye)).stream()
                .filter(c -> !c.getFin().isBefore(d.debut()) && !c.getDebut().isAfter(d.fin()))
                .findFirst().ifPresent(c -> {
                    throw invalide("Une autre absence couvre déjà ces jours",
                            "Du " + jour(c.getDebut()) + " au " + jour(c.getFin()));
                });
        int ouvrables = JoursOuvrables.entre(d.debut(), d.fin());
        BigDecimal jours = d.jours() == null ? BigDecimal.valueOf(ouvrables) : d.jours();
        if (jours.signum() < 0 || jours.compareTo(BigDecimal.valueOf(d.debut().until(d.fin(), ChronoUnit.DAYS) + 1)) > 0) {
            throw invalide("Le nombre de jours ne tient pas entre ces dates", ouvrables + " jours ouvrables d'après le calendrier");
        }
        CongeEmploye c = new CongeEmploye();
        c.setIdEmploye(idEmploye);
        c.setType(d.type());
        c.setDebut(d.debut());
        c.setFin(d.fin());
        c.setJours(jours);
        c.setPaye(d.paye() == null ? d.type().payeParLeCommerce() : d.paye());
        c.setMotif(propre(d.motif(), 300));
        if (!c.isPaye()) {
            exigerPaieOuverte(entreprise, c.getDebut(), c.getFin());
        }
        return decrire(conges.save(c), e);
    }

    @Transactional
    public void annulerAbsence(Long id) {
        Entreprise entreprise = option.exiger();
        CongeEmploye c = conges.findById(id).filter(x -> !x.isAnnule()
                        && employes.findByIdAndIdEntreprise(x.getIdEmploye(), entreprise.getId()).isPresent())
                .orElseThrow(() -> introuvable("congé", id));
        if (!c.isPaye()) {
            exigerPaieOuverte(entreprise, c.getDebut(), c.getFin());
        }
        c.setAnnule(true);
        conges.save(c);
    }

    // --- Pour la paie -------------------------------------------------------------------------

    /** Le contrat qui vaut ce jour-la ; a defaut le premier, pour un employe qui commence plus tard. */
    public static ContratEmploye contratAu(LocalDate jour, List<ContratEmploye> duPlusRecent) {
        return duPlusRecent.stream().filter(c -> !c.getDebut().isAfter(jour)).findFirst()
                .orElse(duPlusRecent.isEmpty() ? null : duPlusRecent.get(duPlusRecent.size() - 1));
    }

    // --- Outils -------------------------------------------------------------------------------

    private List<EmployeDto> decrire(Entreprise entreprise, List<Employe> liste) {
        if (liste.isEmpty()) {
            return List.of();
        }
        LocalDate aujourdhui = calendrier.aujourdhui();
        List<Long> ids = liste.stream().map(Employe::getId).toList();
        Map<Long, List<ContratEmploye>> parEmploye = contrats.findAllByIdEmployeInOrderByDebutDesc(ids).stream()
                .collect(Collectors.groupingBy(ContratEmploye::getIdEmploye));
        Map<Long, List<CongeEmploye>> absences = conges.findAllByIdEmployeInAndAnnuleFalseOrderByDebutDesc(ids).stream()
                .collect(Collectors.groupingBy(CongeEmploye::getIdEmploye));
        Map<Long, String> nomsDesSites = sites.findAllByIdEntrepriseOrderByPrincipalDescNomAsc(entreprise.getId()).stream()
                .collect(Collectors.toMap(Site::getId, Site::getNom));
        BigDecimal parMois = reglages.findByIdEntreprise(entreprise.getId()).map(ReglagesPaie::getJoursCongeParMois)
                .orElse(ReglagesPaie.CONGE_LEGAL);
        return liste.stream().map(e -> {
            List<ContratEmploye> siens = parEmploye.getOrDefault(e.getId(), List.of());
            ContratEmploye actuel = contratAu(aujourdhui, siens);
            SoldeConges solde = SoldeConges.au(aujourdhui, e, absences.getOrDefault(e.getId(), List.of()), parMois);
            return new EmployeDto(e.getId(), e.getMatricule(), e.getNom(), e.getPrenoms(), e.getSexe(), e.getDateNaissance(),
                    e.getLieuNaissance(), e.getNumeroCni(), e.getNumeroCnps(), e.getNiu(), e.getTelephone(), e.getEmail(),
                    e.getAdresse(), e.getSituation(), e.getContactUrgence(), e.getIdSite(),
                    e.getIdSite() == null ? null : nomsDesSites.get(e.getIdSite()), List.copyOf(e.getEnfants()),
                    e.getEmbauche(), e.anciennete(e.getSortie() == null ? aujourdhui : e.getSortie()), e.getSortie(),
                    e.getMotifSortie(), e.getCongesReprise(), e.getCongesRepriseLe(), e.getCarteInvaliditeAu(),
                    e.getPremierEmploiLe(),
                    actuel == null ? null : ContratDto.de(actuel), siens.stream().map(ContratDto::de).toList(),
                    solde, alertes(e, siens, aujourdhui));
        }).toList();
    }

    /** Ce qui demande un geste : une fin qui approche, un numero sans lequel on ne declare pas. */
    private static List<String> alertes(Employe e, List<ContratEmploye> contrats, LocalDate aujourdhui) {
        List<String> alertes = new ArrayList<>();
        if (e.getSortie() != null) {
            if (!e.getSortie().isBefore(aujourdhui)) {
                alertes.add("Départ le " + jour(e.getSortie()));
            }
            return alertes;
        }
        ContratEmploye dernier = contrats.isEmpty() ? null : contrats.get(0);
        if (dernier != null && dernier.getFin() != null) {
            if (dernier.getFin().isBefore(aujourdhui)) {
                alertes.add("Contrat terminé depuis le " + jour(dernier.getFin()));
            } else if (!dernier.getFin().isAfter(aujourdhui.plusDays(JOURS_D_ALERTE))) {
                alertes.add("Fin de contrat le " + jour(dernier.getFin()));
            }
        }
        if (dernier != null && dernier.getFinEssai() != null && !dernier.getFinEssai().isBefore(aujourdhui)
                && !dernier.getFinEssai().isAfter(aujourdhui.plusDays(JOURS_D_ALERTE))) {
            alertes.add("Fin d'essai le " + jour(dernier.getFinEssai()));
        }
        if (!StringUtils.hasText(e.getNumeroCnps()) && (dernier == null || dernier.getType() != TypeContrat.STAGE)) {
            alertes.add("Numéro CNPS manquant");
        }
        LocalDate carte = e.getCarteInvaliditeAu();
        if (carte != null && !carte.isAfter(aujourdhui.plusDays(JOURS_D_ALERTE))) {
            alertes.add((carte.isBefore(aujourdhui) ? "Carte d'invalidité expirée depuis le " : "Carte d'invalidité valable jusqu'au ") + jour(carte));
        }
        return alertes;
    }

    private void remplir(Entreprise entreprise, Employe e, DossierDto d) {
        List<String> erreurs = new ArrayList<>();
        if (!StringUtils.hasText(d.nom())) {
            erreurs.add("Le nom est obligatoire");
        }
        if (d.sexe() == null) {
            erreurs.add("Le sexe est obligatoire");
        }
        if (d.embauche() == null) {
            erreurs.add("La date d'embauche est obligatoire");
        } else if (e.getSortie() != null && e.getSortie().isBefore(d.embauche())) {
            erreurs.add("L'embauche ne peut pas suivre le départ");
        } else if (d.dateNaissance() != null && d.dateNaissance().plusYears(14).isAfter(d.embauche())) {
            // Quatorze ans : l'age minimum d'admission a l'emploi (Code du travail, article 86).
            erreurs.add("On ne peut pas employer une personne de moins de 14 ans : vérifiez la date de naissance");
        }
        if ((d.congesReprise() == null) != (d.congesRepriseLe() == null)) {
            erreurs.add("La reprise des congés demande un solde et sa date");
        } else if (d.congesRepriseLe() != null && d.embauche() != null && (d.congesRepriseLe().isBefore(d.embauche())
                || d.congesRepriseLe().isAfter(calendrier.aujourdhui()))) {
            erreurs.add("La reprise des congés doit se situer entre l'embauche et aujourd'hui");
        } else if (d.congesReprise() != null && d.congesReprise().abs().compareTo(BigDecimal.valueOf(999)) > 0) {
            erreurs.add("Le solde de congés repris n'est pas vraisemblable");
        }
        if (d.premierEmploiLe() != null) {
            if (d.dateNaissance() == null) {
                erreurs.add("Pour le premier emploi, indiquez la date de naissance : l'employé doit avoir moins de 35 ans");
            } else if (!d.premierEmploiLe().isBefore(d.dateNaissance().plusYears(35))) {
                erreurs.add("Le premier emploi ne concerne que les personnes de moins de 35 ans le jour de la signature");
            }
            if (d.embauche() != null && d.premierEmploiLe().isAfter(d.embauche())) {
                erreurs.add("Le contrat du premier emploi se signe au plus tard le jour de l'embauche");
            }
        }
        if (d.idSite() != null && sites.findById(d.idSite())
                .filter(s -> Objects.equals(s.getIdEntreprise(), entreprise.getId())).isEmpty()) {
            erreurs.add("Ce site n'existe pas");
        }
        List<LocalDate> enfants = d.enfants() == null ? List.of() : d.enfants();
        if (enfants.stream().anyMatch(n -> n == null || n.isAfter(calendrier.aujourdhui())) || enfants.size() > 30) {
            erreurs.add("La date de naissance d'un enfant est invalide");
        }
        String matricule = propre(d.matricule(), 20);
        if (matricule == null) {
            matricule = e.getMatricule() == null ? prochainMatricule(entreprise.getId()) : e.getMatricule();
        } else if (!matricule.equalsIgnoreCase(e.getMatricule())
                && employes.existsByIdEntrepriseAndMatriculeIgnoreCase(entreprise.getId(), matricule)) {
            erreurs.add("Le matricule " + matricule + " est déjà attribué");
        }
        if (!erreurs.isEmpty()) {
            throw new InvalidEntityException("Le dossier est incomplet", ErrorCodes.EMPLOYE_NOT_VALID, erreurs);
        }
        e.setMatricule(matricule);
        e.setNom(propre(d.nom(), 100));
        e.setPrenoms(propre(d.prenoms(), 100));
        e.setSexe(d.sexe());
        e.setDateNaissance(d.dateNaissance());
        e.setLieuNaissance(propre(d.lieuNaissance(), 100));
        e.setNumeroCni(propre(d.numeroCni(), 30));
        e.setNumeroCnps(propre(d.numeroCnps(), 30));
        e.setNiu(propre(d.niu(), 30));
        e.setTelephone(propre(d.telephone(), 30));
        e.setEmail(propre(d.email(), 150));
        e.setAdresse(propre(d.adresse(), 255));
        e.setSituation(propre(d.situation(), 12));
        e.setContactUrgence(propre(d.contactUrgence(), 200));
        e.setIdSite(d.idSite());
        e.setEmbauche(d.embauche());
        e.setCongesReprise(d.congesReprise());
        e.setCongesRepriseLe(d.congesRepriseLe());
        e.setCarteInvaliditeAu(d.carteInvaliditeAu());
        e.setPremierEmploiLe(d.premierEmploiLe());
        e.getEnfants().clear();
        e.getEnfants().addAll(enfants);
    }

    private void remplir(ContratEmploye c, ContratDto d, Employe e, List<ContratEmploye> avant) {
        List<String> erreurs = new ArrayList<>();
        LocalDate debut = d.debut() == null ? e.getEmbauche() : d.debut();
        BigDecimal heures = d.heuresHebdo() == null ? HEURES_LEGALES : d.heuresHebdo();
        if (d.type() == null) {
            erreurs.add("Le type de contrat est obligatoire");
        }
        if (!StringUtils.hasText(d.poste())) {
            erreurs.add("Le poste est obligatoire");
        }
        if (debut.isBefore(e.getEmbauche())) {
            erreurs.add("Le contrat ne peut pas commencer avant l'embauche");
        }
        if (d.type() == TypeContrat.CDI && d.fin() != null) {
            erreurs.add("Un CDI n'a pas de date de fin");
        }
        if (d.type() != null && d.type() != TypeContrat.CDI && (d.fin() == null || d.fin().isBefore(debut))) {
            erreurs.add("Ce contrat demande une date de fin, après son début");
        } else if (d.type() == TypeContrat.CDD) {
            if (d.fin().isAfter(debut.plusMonths(MOIS_MAX_CDD).minusDays(1))) {
                erreurs.add("Un CDD ne peut pas dépasser deux ans");
            }
            if (avant.stream().filter(a -> a.getType() == TypeContrat.CDD).count() >= 2) {
                erreurs.add("Un CDD ne se renouvelle qu'une fois : passez au CDI");
            }
        }
        if (d.finEssai() != null && d.finEssai().isBefore(debut)) {
            erreurs.add("L'essai finit avant le début du contrat");
        }
        if (heures.signum() <= 0 || heures.compareTo(BigDecimal.valueOf(60)) > 0) {
            erreurs.add("Les heures par semaine doivent être comprises entre 1 et 60");
        }
        if (!erreurs.isEmpty()) {
            throw new InvalidEntityException("Le contrat est incomplet", ErrorCodes.EMPLOYE_NOT_VALID, erreurs);
        }
        c.setType(d.type());
        c.setDebut(debut);
        c.setFin(d.fin());
        c.setFinEssai(d.finEssai());
        c.setPoste(propre(d.poste(), 100));
        c.setCategorie(propre(d.categorie(), 10));
        c.setEchelon(propre(d.echelon(), 5));
        c.setHeuresHebdo(heures);
    }

    private String prochainMatricule(Long idEntreprise) {
        long n = employes.countByIdEntreprise(idEntreprise);
        String matricule;
        do {
            matricule = String.format("E%03d", ++n);
        } while (employes.existsByIdEntrepriseAndMatriculeIgnoreCase(idEntreprise, matricule));
        return matricule;
    }

    /** Une paie validee est imprimee et parfois versee : on ne change plus ce qui l'a calculee. */
    private void exigerPaieOuverte(Entreprise entreprise, LocalDate debut, LocalDate fin) {
        if (periodes.existsByIdEntrepriseAndStatutAndMoisBetween(entreprise.getId(), StatutPeriode.VALIDEE,
                debut.withDayOfMonth(1), fin.withDayOfMonth(1))) {
            throw invalide("La paie de ce mois est déjà validée", "L'administrateur doit d'abord la rouvrir");
        }
    }

    private Employe employe(Entreprise entreprise, Long id) {
        return employes.findByIdAndIdEntreprise(id, entreprise.getId()).orElseThrow(() -> introuvable("employé", id));
    }

    private List<ContratEmploye> contratsDe(Long id) {
        return contrats.findAllByIdEmployeInOrderByDebutDesc(List.of(id));
    }

    private static CongeDto decrire(CongeEmploye c, Employe e) {
        return new CongeDto(c.getId(), c.getIdEmploye(), e.nomComplet(), c.getType(), c.getDebut(), c.getFin(),
                c.getJours(), c.isPaye(), c.getMotif());
    }

    private static String jour(LocalDate date) {
        return java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy").format(date);
    }

    private static String propre(String texte, int longueur) {
        if (!StringUtils.hasText(texte)) {
            return null;
        }
        String net = texte.trim();
        return net.length() > longueur ? net.substring(0, longueur) : net;
    }

    private static InvalidEntityException invalide(String message, String detail) {
        return new InvalidEntityException(message, ErrorCodes.EMPLOYE_NOT_VALID, List.of(detail));
    }

    private static EntityNotFoundException introuvable(String quoi, Long id) {
        return new EntityNotFoundException("Aucun " + quoi + " avec l'identifiant " + id + " n'a été trouvé",
                ErrorCodes.EMPLOYE_NOT_FOUND);
    }
}
