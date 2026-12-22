package com.jumpy.tech.gestionstock.gestiondestock.paie;

import com.jumpy.tech.gestionstock.gestiondestock.AbstractIntegrationTest;
import com.jumpy.tech.gestionstock.gestiondestock.config.security.service.UserDetailsImpl;
import com.jumpy.tech.gestionstock.gestiondestock.dto.EntrepriseDto;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ERole;
import com.jumpy.tech.gestionstock.gestiondestock.exception.AccesRefuseException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.EntityNotFoundException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.AvanceDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.BaremeDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.BulletinResumeDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.ElementsDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.HeuresSupDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.PeriodeDetailDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.PrimeDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.ReglagesDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.RemunerationDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.VersementDto;
import com.jumpy.tech.gestionstock.gestiondestock.rh.MotifSortie;
import com.jumpy.tech.gestionstock.gestiondestock.rh.Personnel;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.ContratDto;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.DemandeCongeDto;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.DossierDto;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.EmployeDto;
import com.jumpy.tech.gestionstock.gestiondestock.rh.RhDtos.SortieDto;
import com.jumpy.tech.gestionstock.gestiondestock.rh.Sexe;
import com.jumpy.tech.gestionstock.gestiondestock.rh.TypeConge;
import com.jumpy.tech.gestionstock.gestiondestock.rh.TypeContrat;
import com.jumpy.tech.gestionstock.gestiondestock.service.EntrepriseService;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Les ressources humaines et la paie de bout en bout : l'option, les droits, le cloisonnement, et ce
 * qui se fige quand une paie est validee.
 */
@AutoConfigureMockMvc
class RhEtPaieTest extends AbstractIntegrationTest {

    private static final String API = "/gestiondestock/v1";
    /** Deux mois pleins derriere nous : on paie des mois finis, quel que soit le jour du test. */
    private static final LocalDate MOIS = LocalDate.now().withDayOfMonth(1).minusMonths(2);
    private static final LocalDate EMBAUCHE = MOIS.minusMonths(6);

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private EntrepriseService entreprises;
    @Autowired
    private Personnel personnel;
    @Autowired
    private Salaires salaires;
    @Autowired
    private Paies paies;
    @Autowired
    private Baremes baremes;
    @Autowired
    private ClasseurPaie classeur;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private com.jumpy.tech.gestionstock.gestiondestock.repository.UtilisateurRepository comptes;

    private Long commerce;

    @BeforeEach
    void unCommerceQuiAPrisLOption() {
        commerce = nouveauCommerce(true);
        connecter(commerce, ERole.ROLE_ADMIN);
    }

    @AfterEach
    void oublier() {
        SecurityContextHolder.clearContext();
        jdbc.update("delete from bareme_paie");
    }

    // --- L'option et les droits ---------------------------------------------------------------

    @Test
    void sans_l_option_rien_ne_s_ouvre() {
        connecter(nouveauCommerce(false), ERole.ROLE_ADMIN);
        assertThatThrownBy(() -> personnel.lister(false)).isInstanceOf(AccesRefuseException.class);
        assertThatThrownBy(() -> paies.lister()).isInstanceOf(AccesRefuseException.class);
        assertThatThrownBy(() -> salaires.reglages()).isInstanceOf(AccesRefuseException.class);
    }

    @Test
    void le_gerant_tient_les_dossiers_mais_ne_voit_aucun_salaire() throws Exception {
        Long id = embaucher("Ngo Bassa", "150000").id();
        String fiche = mockMvc.perform(get(API + "/rh/employes/" + id).with(role(ERole.ROLE_MANAGER)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(fiche).contains("Ngo Bassa").doesNotContain("150000").doesNotContain("salaire");
        for (String chemin : List.of("/paie/employes/" + id, "/paie/periodes", "/paie/reglages")) {
            mockMvc.perform(get(API + chemin).with(role(ERole.ROLE_MANAGER))).andExpect(status().isForbidden());
        }
    }

    @Test
    void le_comptable_prepare_la_paie_et_lit_les_dossiers_sans_les_ecrire() throws Exception {
        embaucher("Tchoua", "150000");
        PeriodeDetailDto p = paies.preparer(mois(MOIS));
        paies.valider(p.periode().id());
        RequestPostProcessor comptable = role(ERole.ROLE_COMPTABLE);
        mockMvc.perform(get(API + "/rh/employes").with(comptable)).andExpect(status().isOk());
        mockMvc.perform(get(API + "/paie/periodes").with(comptable)).andExpect(status().isOk()).andExpect(jsonPath("$[0].bulletins").value(1));
        mockMvc.perform(json(post(API + "/rh/employes"), "{}").with(comptable)).andExpect(status().isForbidden());
        // Rouvrir ce qui est valide revient a l'administrateur.
        mockMvc.perform(post(API + "/paie/periodes/" + p.periode().id() + "/reouverture").with(comptable)).andExpect(status().isForbidden());
        mockMvc.perform(post(API + "/paie/periodes/" + p.periode().id() + "/reouverture").with(role(ERole.ROLE_ADMIN))).andExpect(status().isOk());
    }

    @Test
    void le_reste_du_personnel_ne_sait_que_si_l_option_est_ouverte() throws Exception {
        for (ERole r : List.of(ERole.ROLE_CAISSIER, ERole.ROLE_MAGASINIER)) {
            mockMvc.perform(get(API + "/rh/etat").with(role(r))).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(true));
            mockMvc.perform(get(API + "/rh/employes").with(role(r))).andExpect(status().isForbidden());
            mockMvc.perform(get(API + "/paie/periodes").with(role(r))).andExpect(status().isForbidden());
        }
    }

    @Test
    void seul_l_editeur_ouvre_l_option_et_tient_le_bareme() throws Exception {
        String chemin = API + "/plateforme/commerces/" + commerce + "/rh-paie?active=false";
        mockMvc.perform(post(chemin).with(role(ERole.ROLE_ADMIN))).andExpect(status().isForbidden());
        mockMvc.perform(get(API + "/plateforme/bareme-paie").with(role(ERole.ROLE_ADMIN))).andExpect(status().isForbidden());
        mockMvc.perform(post(chemin).with(role(ERole.ROLE_SUPER_ADMIN))).andExpect(status().isOk()).andExpect(jsonPath("$.rhPaieActive").value(false));
        // La requete a emporte l'identite de ce fil : on se reconnecte.
        connecter(commerce, ERole.ROLE_ADMIN);
        assertThatThrownBy(() -> personnel.lister(false)).isInstanceOf(AccesRefuseException.class);
    }

    @Test
    void un_commerce_ne_voit_ni_ne_touche_ce_qui_est_a_un_autre() {
        Long employe = embaucher("Kamga", "200000").id();
        Long avance = salaires.avancer(employe, avance(TypeAvance.ACOMPTE, "1000", null)).avances().get(0).id();
        PeriodeDetailDto p = paies.preparer(mois(MOIS));
        Long bulletin = p.bulletins().get(0).id();
        Long conge = personnel.absenter(employe, absence(TypeConge.ANNUEL, MOIS, MOIS.plusDays(2), null)).id();

        connecter(nouveauCommerce(true), ERole.ROLE_ADMIN);
        assertThat(personnel.lister(false)).isEmpty();
        assertThat(paies.lister()).isEmpty();
        for (Runnable geste : List.<Runnable>of(() -> personnel.fiche(employe), () -> salaires.lire(employe),
                () -> salaires.annulerAvance(avance), () -> paies.ouvrir(p.periode().id()), () -> paies.bulletin(bulletin),
                () -> paies.valider(p.periode().id()), () -> paies.supprimer(p.periode().id()),
                () -> personnel.annulerAbsence(conge), () -> personnel.partir(employe, new SortieDto(LocalDate.now(), MotifSortie.DEMISSION)))) {
            assertThatThrownBy(geste::run).isInstanceOf(EntityNotFoundException.class);
        }
    }

    // --- Les dossiers -------------------------------------------------------------------------

    @Test
    void le_matricule_se_donne_seul_et_reste_unique() {
        assertThat(embaucher("Un", null).matricule()).isEqualTo("E001");
        assertThat(embaucher("Deux", null).matricule()).isEqualTo("E002");
        assertThatThrownBy(() -> personnel.creer(dossier("Trois", "e002", cdi()))).isInstanceOf(InvalidEntityException.class);
    }

    @Test
    void un_cdd_tient_deux_ans_et_ne_se_renouvelle_qu_une_fois() {
        ContratDto troisAns = cdd(EMBAUCHE, EMBAUCHE.plusYears(3));
        assertThatThrownBy(() -> personnel.creer(dossier("Long", null, troisAns))).isInstanceOf(InvalidEntityException.class);
        Long id = personnel.creer(dossier("Abena", null, cdd(EMBAUCHE, EMBAUCHE.plusMonths(3)))).id();
        personnel.ajouterContrat(id, cdd(EMBAUCHE.plusMonths(4), EMBAUCHE.plusMonths(7)));
        assertThatThrownBy(() -> personnel.ajouterContrat(id, cdd(EMBAUCHE.plusMonths(8), EMBAUCHE.plusMonths(9))))
                .isInstanceOf(InvalidEntityException.class);
        EmployeDto fiche = personnel.ajouterContrat(id, new ContratDto(null, TypeContrat.CDI, EMBAUCHE.plusMonths(8), null, null,
                "Vendeuse", "3", "A", null));
        assertThat(fiche.contrats()).hasSize(3);
        assertThat(fiche.contrat().type()).isEqualTo(TypeContrat.CDI);
    }

    @Test
    void deux_absences_ne_se_chevauchent_pas_et_se_defont() {
        Long id = embaucher("Fouda", null).id();
        Long conge = personnel.absenter(id, absence(TypeConge.ANNUEL, MOIS, MOIS.plusDays(6), null)).id();
        assertThatThrownBy(() -> personnel.absenter(id, absence(TypeConge.MALADIE, MOIS.plusDays(6), MOIS.plusDays(8), null)))
                .isInstanceOf(InvalidEntityException.class);
        personnel.annulerAbsence(conge);
        assertThat(personnel.fiche(id).conges().pris()).isZero();
        personnel.absenter(id, absence(TypeConge.MALADIE, MOIS.plusDays(6), MOIS.plusDays(8), null));
        assertThat(personnel.conges(MOIS, MOIS.plusMonths(1))).hasSize(1);
    }

    // --- La paie ------------------------------------------------------------------------------

    @Test
    void le_mois_se_prepare_se_valide_et_se_verse() throws Exception {
        embaucher("Kamga", "400000");
        embaucher("Atangana", "60000");
        embaucher("Sans salaire", null);
        PeriodeDetailDto p = paies.preparer(mois(MOIS));
        assertThat(p.bulletins()).extracting(BulletinResumeDto::nom).containsExactly("Atangana", "Kamga");
        assertThat(p.sansSalaire()).containsExactly("Sans salaire");
        assertThat(p.periode().net()).isEqualByComparingTo("401749");
        assertThat(p.aDeclarerAvantLe()).isEqualTo(MOIS.plusMonths(1).withDayOfMonth(15));
        assertThat(p.cotisations().stream().filter(c -> c.code().equals("PENSION")).findFirst().orElseThrow().total())
                .isEqualByComparingTo("38640");

        Long bulletin = p.bulletins().get(0).id();
        VersementDto especes = new VersementDto(LocalDate.now(), MoyenVersement.ESPECES, null);
        assertThatThrownBy(() -> paies.verser(bulletin, especes)).isInstanceOf(InvalidEntityException.class);
        paies.valider(p.periode().id());
        assertThatThrownBy(() -> paies.recalculer(p.periode().id())).isInstanceOf(InvalidEntityException.class);
        assertThatThrownBy(() -> paies.supprimer(p.periode().id())).isInstanceOf(InvalidEntityException.class);
        assertThat(paies.verser(bulletin, especes).periode().verses()).isEqualTo(1);
        assertThat(paies.verserTout(p.periode().id(), new VersementDto(LocalDate.now(), MoyenVersement.XEN, "R1")).periode().verses()).isEqualTo(2);
        // Le premier garde son propre versement.
        assertThat(paies.bulletin(bulletin).resume().verseMoyen()).isEqualTo(MoyenVersement.ESPECES);
        assertThatThrownBy(() -> paies.rouvrir(p.periode().id())).isInstanceOf(InvalidEntityException.class);

        byte[] xlsx = classeur.ecrire("Commerce", null, paies.ouvrir(p.periode().id()), paies.bulletins(p.periode().id()));
        try (XSSFWorkbook lu = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            assertThat(lu.getNumberOfSheets()).isEqualTo(3);
            assertThat(lu.getSheetAt(0).getRow(4).getCell(14).getNumericCellValue()).isEqualTo(345019);
        }
    }

    @Test
    void les_mois_se_paient_dans_l_ordre_et_un_seul_brouillon_a_la_fois() {
        embaucher("Kamga", "100000");
        Long premier = paies.preparer(mois(MOIS)).periode().id();
        assertThatThrownBy(() -> paies.preparer(mois(MOIS))).isInstanceOf(InvalidEntityException.class);
        assertThatThrownBy(() -> paies.preparer(mois(MOIS.plusMonths(1)))).isInstanceOf(InvalidEntityException.class);
        paies.valider(premier);
        Long second = paies.preparer(mois(MOIS.plusMonths(1))).periode().id();
        assertThatThrownBy(() -> paies.rouvrir(premier)).isInstanceOf(InvalidEntityException.class);
        paies.supprimer(second);
        assertThatThrownBy(() -> paies.preparer(mois(MOIS.minusMonths(1)))).isInstanceOf(InvalidEntityException.class);
        assertThatThrownBy(() -> paies.preparer(mois(MOIS.plusMonths(3)))).isInstanceOf(InvalidEntityException.class);
        assertThat(paies.rouvrir(premier).periode().statut()).isEqualTo(StatutPeriode.BROUILLON);
    }

    @Test
    void une_avance_se_rend_mois_apres_mois_et_un_recalcul_ne_la_reprend_pas_deux_fois() {
        Long id = embaucher("Kamga", "400000").id();
        Long avance = salaires.avancer(id, avance(TypeAvance.AVANCE, "50000", "30000")).avances().get(0).id();
        PeriodeDetailDto p = paies.preparer(mois(MOIS));
        paies.recalculer(p.periode().id());
        p = paies.recalculer(p.periode().id());
        assertThat(p.bulletins().get(0).netAPayer()).isEqualByComparingTo("315019");
        assertThat(salaires.lire(id).avances().get(0).reste()).isEqualByComparingTo("20000");
        assertThatThrownBy(() -> salaires.annulerAvance(avance)).isInstanceOf(InvalidEntityException.class);
        paies.valider(p.periode().id());
        assertThat(paies.preparer(mois(MOIS.plusMonths(1))).bulletins().get(0).avances()).isEqualByComparingTo("20000");
        assertThat(salaires.lire(id).avances().get(0).reste()).isZero();
    }

    @Test
    void valider_refuse_ce_que_personne_n_a_relu() {
        Long id = embaucher("Kamga", "100000").id();
        Long periode = paies.preparer(mois(MOIS)).periode().id();
        salaires.remunerer(id, salaire("120000"));
        assertThatThrownBy(() -> paies.valider(periode)).isInstanceOf(InvalidEntityException.class);
        assertThat(paies.ouvrir(periode).bulletins().get(0).brut()).isEqualByComparingTo("100000");
        assertThat(paies.recalculer(periode).bulletins().get(0).brut()).isEqualByComparingTo("120000");
        assertThat(paies.valider(periode).periode().statut()).isEqualTo(StatutPeriode.VALIDEE);
        // Une fois valide, ni le salaire ni une absence retenue ne changent ce mois-la.
        assertThatThrownBy(() -> salaires.remunerer(id, salaire("130000"))).isInstanceOf(InvalidEntityException.class);
        assertThatThrownBy(() -> personnel.absenter(id, absence(TypeConge.SANS_SOLDE, MOIS, MOIS.plusDays(3), null)))
                .isInstanceOf(InvalidEntityException.class);
    }

    @Test
    void les_heures_et_les_primes_du_mois_survivent_au_recalcul() {
        embaucher("Kamga", "173333");
        PeriodeDetailDto p = paies.preparer(mois(MOIS));
        Long bulletin = p.bulletins().get(0).id();
        paies.saisir(bulletin, new ElementsDto(new HeuresSupDto(new BigDecimal("8"), null, null, null, null),
                List.of(new PrimeDto("Fin d'année", new BigDecimal("10000"), true, false))));
        assertThat(paies.recalculer(p.periode().id()).bulletins().get(0).brut()).isEqualByComparingTo("192933");
        assertThatThrownBy(() -> paies.saisir(bulletin, new ElementsDto(new HeuresSupDto(new BigDecimal("-1"), null, null, null, null), null)))
                .isInstanceOf(InvalidEntityException.class);
    }

    @Test
    void une_absence_sans_solde_et_un_depart_reduisent_le_mois() {
        Long id = embaucher("Kamga", "260000").id();
        personnel.absenter(id, absence(TypeConge.SANS_SOLDE, MOIS, MOIS.plusDays(9), null));
        var fiche = paies.preparer(mois(MOIS));
        var b = paies.bulletin(fiche.bulletins().get(0).id());
        assertThat(b.joursPayes()).isLessThan(b.joursOuvrables());
        BigDecimal attendu = new BigDecimal("260000").multiply(b.joursPayes()).divide(b.joursOuvrables(), 0, java.math.RoundingMode.HALF_UP);
        assertThat(b.resume().brut()).isEqualByComparingTo(attendu);
        personnel.partir(id, new SortieDto(MOIS.minusDays(1), MotifSortie.DEMISSION));
        assertThat(paies.recalculer(fiche.periode().id()).bulletins()).isEmpty();
        assertThat(personnel.lister(true)).hasSize(1);
        personnel.revenir(id);
        assertThat(paies.recalculer(fiche.periode().id()).bulletins()).hasSize(1);
    }

    @Test
    void un_nouveau_bareme_vaut_a_partir_de_son_mois() {
        embaucher("Kamga", "400000");
        BigDecimal avant = paies.preparer(mois(MOIS)).bulletins().get(0).netAPayer();
        paies.valider(paies.lister().get(0).id());
        Long client = commerce;
        connecter(null, ERole.ROLE_SUPER_ADMIN);
        Bareme b = baremes.lire(null).bareme();
        baremes.enregistrer(new BaremeDto(MOIS.plusMonths(1), "Loi de finances", new Bareme(b.seuilImposition(), b.fraisProfessionnels(), b.plafondFraisProfessionnels(),
                b.deductionAnnuelle(), b.irpp(), b.cac(), new BigDecimal("2"), b.cfcEmployeur(), b.fne(), b.pensionSalarie(),
                b.pensionEmployeur(), b.plafondCnps(), b.familleGeneral(), b.familleAgricole(), b.familleEnseignement(), b.risqueA(),
                b.risqueB(), b.risqueC(), b.redevance(), b.developpementLocal(), b.avantageLogement(), b.avantageElectricite(),
                b.avantageEau(), b.avantageDomestique(), b.avantageVehicule(), b.avantageNourriture(), b.avantageTelephone(), b.avantageCarburant(), b.avantageGardiennage(), b.avantageInternet(), b.hsJour1(), b.hsJour2(),
                b.hsJour3(), b.hsDimanche(), b.hsNuit(), b.ancienneteAPartirDe(), b.anciennetePremierTaux(), b.ancienneteParAnnee(),
                b.partSaisissable(), b.smig()), null));
        connecter(client, ERole.ROLE_ADMIN);
        PeriodeDetailDto suivant = paies.preparer(mois(MOIS.plusMonths(1)));
        assertThat(suivant.bulletins().get(0).netAPayer()).isEqualByComparingTo(avant.subtract(new BigDecimal("4000")));
        paies.supprimer(suivant.periode().id());
        assertThat(paies.rouvrir(paies.lister().get(0).id()).bulletins().get(0).netAPayer()).isEqualByComparingTo(avant);
    }

    @Test
    void les_reglages_changent_la_charge_du_commerce() {
        embaucher("Kamga", "100000");
        PeriodeDetailDto p = paies.preparer(mois(MOIS));
        BigDecimal avant = p.bulletins().get(0).chargesPatronales();
        salaires.regler(new ReglagesDto("123-456", RegimeCnps.GENERAL, GroupeRisque.B, new BigDecimal("2"), true));
        PeriodeDetailDto apres = paies.recalculer(p.periode().id());
        assertThat(apres.bulletins().get(0).chargesPatronales()).isEqualByComparingTo(avant.add(new BigDecimal("750")));
        assertThatThrownBy(() -> salaires.regler(new ReglagesDto(null, RegimeCnps.GENERAL, GroupeRisque.A, BigDecimal.ONE, true)))
                .isInstanceOf(InvalidEntityException.class);
    }

    @Test
    void les_dispenses_suivent_leurs_dates() {
        LocalDate fin = MOIS.withDayOfMonth(MOIS.lengthOfMonth());
        EmployeDto e = embaucher("Kamga", "400000");
        PeriodeDetailDto p = paies.preparer(mois(MOIS));
        BigDecimal plein = p.bulletins().get(0).netAPayer();

        personnel.modifier(e.id(), avecDispense(e, null, fin, null));
        PeriodeDetailDto dispense = paies.recalculer(p.periode().id());
        assertThat(dispense.bulletins().get(0).netAPayer()).isGreaterThan(plein);
        assertThat(dispense.cotisations()).filteredOn(c -> List.of("IRPP", "CAC", "TDL", "CFC", "FNE").contains(c.code()))
                .hasSize(5).allSatisfy(c -> assertThat(c.total()).isZero());

        // Expiree la veille de la fin du mois : plus de dispense.
        personnel.modifier(e.id(), avecDispense(e, null, fin.minusDays(1), null));
        assertThat(paies.recalculer(p.periode().id()).bulletins().get(0).netAPayer()).isEqualByComparingTo(plein);
    }

    @Test
    void le_premier_emploi_vaut_trois_ans_et_avant_trente_cinq_ans() {
        EmployeDto e = embaucher("Kamga", "400000");
        LocalDate naissance = EMBAUCHE.minusYears(30);
        personnel.modifier(e.id(), avecDispense(e, naissance, null, EMBAUCHE));
        com.jumpy.tech.gestionstock.gestiondestock.rh.Employe fiche = new com.jumpy.tech.gestionstock.gestiondestock.rh.Employe();
        fiche.setPremierEmploiLe(EMBAUCHE);
        assertThat(fiche.dispensePremierEmploi(EMBAUCHE)).isTrue();
        assertThat(fiche.dispensePremierEmploi(EMBAUCHE.plusYears(3).minusDays(1))).isTrue();
        assertThat(fiche.dispensePremierEmploi(EMBAUCHE.plusYears(3))).isFalse();

        assertThatThrownBy(() -> personnel.modifier(e.id(), avecDispense(e, null, null, EMBAUCHE)))
                .isInstanceOf(InvalidEntityException.class);
        assertThatThrownBy(() -> personnel.modifier(e.id(), avecDispense(e, EMBAUCHE.minusYears(35), null, EMBAUCHE)))
                .isInstanceOf(InvalidEntityException.class);
    }

    // --- L'equipe deja en place ---------------------------------------------------------------

    @Test
    void un_membre_de_l_equipe_devient_employe_sans_que_son_compte_change() throws Exception {
        Long caissiere = compte(commerce, "Ngo Bassa", "Rose", "+237 699 11 22 33", true);
        compte(commerce, "Ferme", "Paul", null, false);
        String avant = jdbc.queryForObject("select u::text from utilisateur u where id = ?", String.class, caissiere);

        assertThat(personnel.equipeSansDossier()).singleElement().satisfies(m -> {
            assertThat(m.idUtilisateur()).isEqualTo(caissiere);
            assertThat(m.roles()).containsExactly(ERole.ROLE_CAISSIER);
            assertThat(m.dateNaissance()).isEqualTo(LocalDate.of(1995, 3, 2));
            assertThat(m.idEmployeProbable()).isNull();
        });
        EmployeDto e = personnel.creer(dossier("Ngo Bassa", null, cdi()), caissiere);
        assertThat(e.idUtilisateur()).isEqualTo(caissiere);
        assertThat(e.compte()).startsWith("membre-");
        assertThat(personnel.equipeSansDossier()).isEmpty();
        assertThat(jdbc.queryForObject("select u::text from utilisateur u where id = ?", String.class, caissiere)).isEqualTo(avant);

        // Un compte, un dossier ; et corriger le dossier ne perd pas le lien.
        assertThatThrownBy(() -> personnel.creer(dossier("Double", null, cdi()), caissiere)).isInstanceOf(InvalidEntityException.class);
        assertThat(personnel.modifier(e.id(), dossier("Ngo Bassa", e.matricule(), null)).idUtilisateur()).isEqualTo(caissiere);

        // Le compte supprime, le dossier et ses bulletins restent.
        jdbc.update("delete from user_roles where user_id = ?", caissiere);
        jdbc.update("delete from utilisateur where id = ?", caissiere);
        assertThat(jdbc.queryForObject("select id_utilisateur from employe where id = ?", Long.class, e.id())).isNull();
    }

    @Test
    void un_dossier_deja_saisi_se_propose_puis_se_relie_et_se_detache() {
        Long parNom = compte(commerce, "Tchoua", "Éric", null, true);
        EmployeDto dossier = personnel.creer(dossier("Eric TCHOUA", null, cdi()));
        assertThat(personnel.equipeSansDossier().get(0).idEmployeProbable()).isEqualTo(dossier.id());

        assertThat(personnel.relier(dossier.id(), parNom).idUtilisateur()).isEqualTo(parNom);
        Long autre = compte(commerce, "Autre", "Jean", null, true);
        assertThatThrownBy(() -> personnel.relier(dossier.id(), autre)).isInstanceOf(InvalidEntityException.class);
        assertThat(personnel.detacher(dossier.id()).compte()).isNull();
        assertThat(personnel.equipeSansDossier()).hasSize(2);
    }

    @Test
    void qui_n_est_pas_employe_s_ecarte_et_se_reprend() {
        Long patron = compte(commerce, "Patron", "Luc", null, true);
        personnel.ecarter(patron, true);
        personnel.ecarter(patron, true);
        assertThat(personnel.equipeSansDossier()).singleElement().satisfies(m -> assertThat(m.ecarte()).isTrue());
        personnel.ecarter(patron, false);
        assertThat(personnel.equipeSansDossier()).singleElement().satisfies(m -> assertThat(m.ecarte()).isFalse());
    }

    @Test
    void l_equipe_d_un_autre_commerce_ne_se_lit_ni_ne_se_relie() throws Exception {
        Long voisin = compte(nouveauCommerce(true), "Voisin", "Ali", null, true);
        assertThat(personnel.equipeSansDossier()).isEmpty();
        Long mien = embaucher("Kamga", null).id();
        for (Runnable geste : List.<Runnable>of(() -> personnel.relier(mien, voisin), () -> personnel.ecarter(voisin, true),
                () -> personnel.creer(dossier("Voisin", null, cdi()), voisin))) {
            assertThatThrownBy(geste::run).isInstanceOf(EntityNotFoundException.class);
        }
        mockMvc.perform(get(API + "/rh/equipe").with(role(ERole.ROLE_CAISSIER))).andExpect(status().isForbidden());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .put(API + "/rh/employes/" + mien + "/compte/" + voisin).with(role(ERole.ROLE_COMPTABLE))).andExpect(status().isForbidden());
    }

    // --- Outils -------------------------------------------------------------------------------

    private Long compte(Long entreprise, String nom, String prenoms, String telephone, boolean actif) {
        com.jumpy.tech.gestionstock.gestiondestock.entities.Utilisateur u =
                new com.jumpy.tech.gestionstock.gestiondestock.entities.Utilisateur("membre-" + UUID.randomUUID(),
                        UUID.randomUUID() + "@exemple.cm", "x");
        u.setNom(nom);
        u.setPrenoms(prenoms);
        u.setNumTel(telephone);
        u.setActif(actif);
        u.setDateNaissance(java.time.Instant.parse("1995-03-01T23:30:00Z"));
        Long id = comptes.save(u).getId();
        jdbc.update("update utilisateur set id_entreprise = ? where id = ?", entreprise, id);
        jdbc.update("insert into user_roles (user_id, role_id) select ?, min(id) from role where role_name = 'ROLE_CAISSIER'", id);
        return id;
    }

    private EmployeDto embaucher(String nom, String salaire) {
        EmployeDto e = personnel.creer(dossier(nom, null, cdi()));
        if (salaire != null) {
            salaires.remunerer(e.id(), salaire(salaire));
        }
        return e;
    }

    private static DossierDto dossier(String nom, String matricule, ContratDto contrat) {
        return new DossierDto(matricule, nom, null, Sexe.F, null, null, null, null, null, null, null, null, null, null, null,
                List.of(), EMBAUCHE, null, null, null, null, contrat);
    }

    private static DossierDto avecDispense(EmployeDto e, LocalDate naissance, LocalDate carte, LocalDate premierEmploi) {
        return new DossierDto(e.matricule(), e.nom(), null, Sexe.F, naissance, null, null, null, null, null, null, null, null, null, null,
                List.of(), e.embauche(), null, null, carte, premierEmploi, null);
    }

    private static ContratDto cdi() {
        return new ContratDto(null, TypeContrat.CDI, null, null, null, "Vendeuse", null, null, null);
    }

    private static ContratDto cdd(LocalDate debut, LocalDate fin) {
        return new ContratDto(null, TypeContrat.CDD, debut, fin, null, "Vendeuse", null, null, null);
    }

    private static RemunerationDto salaire(String base) {
        return new RemunerationDto(null, MOIS, new BigDecimal(base), null, false, false, false, false, 0, 0, false, false, false, false, List.of());
    }

    private static AvanceDto avance(TypeAvance type, String montant, String mensualite) {
        return new AvanceDto(null, type, MOIS, new BigDecimal(montant), mensualite == null ? null : new BigDecimal(mensualite), null,
                MoyenVersement.ESPECES, null);
    }

    private static DemandeCongeDto absence(TypeConge type, LocalDate debut, LocalDate fin, Boolean paye) {
        return new DemandeCongeDto(type, debut, fin, null, paye, null);
    }

    private static String mois(LocalDate jour) {
        return jour.toString().substring(0, 7);
    }

    private Long nouveauCommerce(boolean option) {
        String nom = "Paie " + UUID.randomUUID();
        Long id = entreprises.save(EntrepriseDto.builder().nom(nom).registreCommerce("RC-" + nom.substring(5, 18))
                .email(nom.substring(5, 18) + "@exemple.cm").tel("699000000").build()).getId();
        jdbc.update("update entreprise set rh_paie_active = ? where id = ?", option, id);
        return id;
    }

    private static UserDetailsImpl personne(Long entreprise, ERole role) {
        return new UserDetailsImpl(1L, "testeur", "testeur@exemple.cm", "x", entreprise, List.of(new SimpleGrantedAuthority(role.name())));
    }

    private static void connecter(Long entreprise, ERole role) {
        UserDetailsImpl u = personne(entreprise, role);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(u, null, u.getAuthorities()));
    }

    private RequestPostProcessor role(ERole role) {
        return SecurityMockMvcRequestPostProcessors.user(personne(commerce, role));
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder requete, String corps) {
        return requete.contentType(MediaType.APPLICATION_JSON).content(corps);
    }
}
