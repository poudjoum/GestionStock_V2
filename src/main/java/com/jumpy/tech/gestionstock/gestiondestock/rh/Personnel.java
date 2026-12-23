package com.jumpy.tech.gestionstock.gestiondestock.rh;

import com.jumpy.tech.gestionstock.gestiondestock.entities.Entreprise;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Role;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Site;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Utilisateur;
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
import com.jumpy.tech.gestionstock.gestiondestock.repository.UtilisateurRepository;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.CongeDto;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.ContratDto;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.DemandeCongeDto;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.DossierDto;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.EmployeDto;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.MembreDto;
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
    private static final java.time.ZoneId DOUALA = java.time.ZoneId.of("Africa/Douala");
    private static final BigDecimal HEURES_LEGALES = BigDecimal.valueOf(40);

    private final OptionRh option;
    private final EmployeRepository employes;
    private final ContratEmployeRepository contrats;
    private final CongeEmployeRepository conges;
    private final SiteRepository sites;
    private final ReglagesPaieRepository reglages;
    private final PeriodePaieRepository periodes;
    private final Calendrier calendrier;
    private final UtilisateurRepository comptes;

    public Personnel(OptionRh option, EmployeRepository employes, ContratEmployeRepository contrats,
                     CongeEmployeRepository conges, SiteRepository sites, ReglagesPaieRepository reglages,
                     PeriodePaieRepository periodes, Calendrier calendrier, UtilisateurRepository comptes) {
        this.option = option;
        this.employes = employes;
        this.contrats = contrats;
        this.conges = conges;
        this.sites = sites;
        this.reglages = reglages;
        this.periodes = periodes;
        this.calendrier = calendrier;
        this.comptes = comptes;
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
        return creer(d, null);
    }

    /** `idCompte` : le membre de l'equipe dont c'est le dossier, ou nul. */
    @Transactional
    public EmployeDto creer(DossierDto d, Long idCompte) {
        Entreprise entreprise = option.exiger();
        Employe e = new Employe();
        if (idCompte != null) {
            e.setIdUtilisateur(compteLibre(entreprise, idCompte).getId());
            employes.reprendre(idCompte);
        }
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

    // --- L'equipe deja en place ---------------------------------------------------------------

    /**
     * Les comptes ouverts du commerce qui n'ont pas de dossier d'employe. Rien ne se cree d'office :
     * un compte ne dit ni le sexe, ni l'embauche, ni le contrat, et on ne les invente pas.
     */
    @Transactional(readOnly = true)
    public List<MembreDto> equipeSansDossier() {
        Entreprise entreprise = option.exiger();
        List<Employe> dossiers = employes.findAllByIdEntrepriseOrderByNomAscPrenomsAsc(entreprise.getId());
        java.util.Set<Long> relies = dossiers.stream().map(Employe::getIdUtilisateur).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        List<Employe> sansCompte = dossiers.stream().filter(e -> e.getIdUtilisateur() == null).toList();
        List<Utilisateur> membres = comptes.findAllByEntrepriseId(entreprise.getId()).stream()
                .filter(u -> u.isActif() && !relies.contains(u.getId()))
                .sorted(Comparator.comparing(Personnel::cleDuNom))
                .toList();
        if (membres.isEmpty()) {
            return List.of();
        }
        List<Long> ecartes = employes.ecartes(membres.stream().map(Utilisateur::getId).toList());
        return membres.stream().map(u -> new MembreDto(u.getId(), u.getUsername(), u.getNom(), u.getPrenoms(),
                u.getRoles().stream().map(Role::getRoleName).sorted().toList(), u.getNumTel(), u.getEmail(), adresse(u),
                u.getDateNaissance() == null ? null : u.getDateNaissance().atZone(DOUALA).toLocalDate(),
                u.getSiteDefaut() == null ? null : u.getSiteDefaut().getId(),
                sansCompte.stream().filter(e -> seRessemblent(e, u)).map(Employe::getId).findFirst().orElse(null),
                ecartes.contains(u.getId()))).toList();
    }

    /** Le dossier existait deja, saisi a la main : on dit de quel compte il est. */
    @Transactional
    public EmployeDto relier(Long id, Long idCompte) {
        Entreprise entreprise = option.exiger();
        Employe e = employe(entreprise, id);
        if (e.getIdUtilisateur() != null) {
            throw invalide("Ce dossier est déjà relié à un compte", "Détachez-le d'abord");
        }
        e.setIdUtilisateur(compteLibre(entreprise, idCompte).getId());
        employes.reprendre(idCompte);
        employes.save(e);
        return fiche(id);
    }

    @Transactional
    public EmployeDto detacher(Long id) {
        Employe e = employe(option.exiger(), id);
        e.setIdUtilisateur(null);
        employes.save(e);
        return fiche(id);
    }

    /** Le patron, un comptable externe : ils ouvrent l'application sans etre employes. */
    @Transactional
    public void ecarter(Long idCompte, boolean ecarte) {
        Utilisateur compte = compteLibre(option.exiger(), idCompte);
        if (ecarte) {
            employes.ecarter(compte.getId());
        } else {
            employes.reprendre(compte.getId());
        }
    }

    private Utilisateur compteLibre(Entreprise entreprise, Long idCompte) {
        Utilisateur compte = comptes.findById(idCompte)
                .filter(u -> u.getEntreprise() != null && u.getEntreprise().getId().equals(entreprise.getId()))
                .orElseThrow(() -> introuvable("compte", idCompte));
        if (employes.existsByIdUtilisateur(idCompte)) {
            throw invalide("Ce membre de l'équipe a déjà un dossier", "Ouvrez-le depuis la liste des employés");
        }
        return compte;
    }

    /** Meme telephone, meme courriel, ou meme nom complet quel que soit l'ordre des mots. */
    private static boolean seRessemblent(Employe e, Utilisateur u) {
        String tel = neufChiffres(u.getNumTel());
        return (tel != null && tel.equals(neufChiffres(e.getTelephone())))
                || (StringUtils.hasText(u.getEmail()) && u.getEmail().trim().equalsIgnoreCase(
                        e.getEmail() == null ? null : e.getEmail().trim()))
                || (!cleDuNom(u).isEmpty() && cleDuNom(u).equals(cleDuNom(e.getNom(), e.getPrenoms())));
    }

    private static String cleDuNom(Utilisateur u) {
        return cleDuNom(u.getNom(), u.getPrenoms());
    }

    private static String cleDuNom(String nom, String prenoms) {
        String tout = java.text.Normalizer.normalize((nom == null ? "" : nom) + " " + (prenoms == null ? "" : prenoms),
                java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(java.util.Locale.ROOT).trim();
        return java.util.Arrays.stream(tout.split("[\\s-]+")).sorted().collect(Collectors.joining(" "));
    }

    /** Sans l'indicatif ni les espaces : « +237 699 00 00 01 » et « 699000001 » sont le meme numero. */
    private static String neufChiffres(String telephone) {
        String chiffres = telephone == null ? "" : telephone.replaceAll("\\D", "");
        return chiffres.length() < 9 ? null : chiffres.substring(chiffres.length() - 9);
    }

    private static String adresse(Utilisateur u) {
        return u.getAdresse() == null ? null : java.util.stream.Stream.of(u.getAdresse().getAdresse1(),
                        u.getAdresse().getAdresse2(), u.getAdresse().getVille())
                .filter(StringUtils::hasText).collect(Collectors.collectingAndThen(Collectors.joining(", "),
                        t -> t.isEmpty() ? null : t));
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
        List<Long> relies = liste.stream().map(Employe::getIdUtilisateur).filter(Objects::nonNull).toList();
        Map<Long, String> identifiants = relies.isEmpty() ? Map.of() : comptes.findAllById(relies).stream()
                .collect(Collectors.toMap(Utilisateur::getId, Utilisateur::getUsername));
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
                    solde, alertes(e, siens, aujourdhui), e.getIdUtilisateur(),
                    e.getIdUtilisateur() == null ? null : identifiants.get(e.getIdUtilisateur()));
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
            int limite = Employe.ageLimitePremierEmploi(d.sexe(), d.premierEmploiLe());
            if (d.dateNaissance() == null) {
                erreurs.add("Pour le premier emploi, indiquez la date de naissance : l'employé doit avoir moins de " + limite + " ans");
            } else if (!d.premierEmploiLe().isBefore(d.dateNaissance().plusYears(limite))) {
                erreurs.add("Le premier emploi ne concerne que les personnes de moins de " + limite + " ans le jour de la signature");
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
