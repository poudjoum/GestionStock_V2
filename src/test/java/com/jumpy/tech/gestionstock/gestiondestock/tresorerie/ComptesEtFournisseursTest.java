package com.jumpy.tech.gestionstock.gestiondestock.tresorerie;

import com.jumpy.tech.gestionstock.gestiondestock.AbstractIntegrationTest;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.ClotureDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.MouvementDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.OuvertureDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionCaisseDtos.ValidationDto;
import com.jumpy.tech.gestionstock.gestiondestock.caisse.SessionsDeCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.config.security.service.UserDetailsImpl;
import com.jumpy.tech.gestionstock.gestiondestock.dto.ArticleDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.CategoryDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.CommandeFourDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.EntrepriseDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.FournisseurDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.LigneCmndeFournisseurDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.LigneReceptionDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.LigneVenteDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.ReglementDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.VenteDto;
import com.jumpy.tech.gestionstock.gestiondestock.entities.DestinationVersement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ERole;
import com.jumpy.tech.gestionstock.gestiondestock.entities.EtatCommande;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.TypeMouvementCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.exception.EntityNotFoundException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.ActiviteFiscale;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.Bilans;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.CategorieDepense;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.CentreImpots;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.Depenses;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.Fiscalite;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.BilanDto;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.DepenseDto;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.PeriodeBilan;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.ReglagesFiscauxDto;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.RegimeFiscal;
import com.jumpy.tech.gestionstock.gestiondestock.promotion.Calendrier;
import com.jumpy.tech.gestionstock.gestiondestock.service.ArticleService;
import com.jumpy.tech.gestionstock.gestiondestock.service.CategoryService;
import com.jumpy.tech.gestionstock.gestiondestock.service.CommandeFourService;
import com.jumpy.tech.gestionstock.gestiondestock.service.EntrepriseService;
import com.jumpy.tech.gestionstock.gestiondestock.service.FactureService;
import com.jumpy.tech.gestionstock.gestiondestock.service.FournisseurService;
import com.jumpy.tech.gestionstock.gestiondestock.service.VenteService;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.CompteDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.EtatFactureFournisseur;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.FactureFournisseurDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.OperationDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.ReglementFournisseurDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.ReleveDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.RepriseDto;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.ReversementDto;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Les comptes du commerce, ce qu'il doit a ses fournisseurs, et les regles du Code des impots 2026. */
@AutoConfigureMockMvc
class ComptesEtFournisseursTest extends AbstractIntegrationTest {

    private static final String API = "/gestiondestock/v1/tresorerie";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private EntrepriseService entreprises;
    @Autowired
    private CategoryService categories;
    @Autowired
    private ArticleService articles;
    @Autowired
    private FournisseurService fournisseurs;
    @Autowired
    private CommandeFourService commandes;
    @Autowired
    private VenteService ventes;
    @Autowired
    private FactureService facturesClients;
    @Autowired
    private SessionsDeCaisse caisses;
    @Autowired
    private Comptes comptes;
    @Autowired
    private FacturesFournisseurs factures;
    @Autowired
    private Depenses depenses;
    @Autowired
    private Fiscalite fiscalite;
    @Autowired
    private Bilans bilans;
    @Autowired
    private Calendrier calendrier;
    @Autowired
    private JdbcTemplate jdbc;

    private LocalDate aujourdhui;
    private Long commerce;
    private Long admin;
    private Long article;
    private FournisseurDto fournisseur;

    @BeforeEach
    void unCommerce() {
        aujourdhui = calendrier.aujourdhui();
        admin = ThreadLocalRandom.current().nextLong(1_000_000L, Long.MAX_VALUE / 2);
        commerce = nouveauCommerce();
        article = nouvelArticle();
        fournisseur = nouveauFournisseur();
    }

    @AfterEach
    void oublier() {
        SecurityContextHolder.clearContext();
    }

    // --- Les droits ---------------------------------------------------------------------------

    @Test
    void ni_le_gerant_ni_le_magasinier_ni_le_caissier_ne_voient_les_comptes() throws Exception {
        for (ERole r : List.of(ERole.ROLE_ADMIN, ERole.ROLE_COMPTABLE)) {
            mockMvc.perform(get(API + "/comptes").with(SecurityMockMvcRequestPostProcessors.user(personne(admin, r)))).andExpect(status().isOk());
            mockMvc.perform(get(API + "/factures").with(SecurityMockMvcRequestPostProcessors.user(personne(admin, r)))).andExpect(status().isOk());
        }
        for (ERole r : List.of(ERole.ROLE_MANAGER, ERole.ROLE_MAGASINIER, ERole.ROLE_CAISSIER)) {
            for (String chemin : List.of("/comptes", "/factures", "/tiroirs", "/commandes/1/proposition")) {
                mockMvc.perform(get(API + chemin).with(SecurityMockMvcRequestPostProcessors.user(personne(admin, r)))).andExpect(status().isForbidden());
            }
            mockMvc.perform(post(API + "/operations").contentType("application/json").content("{}")
                    .with(SecurityMockMvcRequestPostProcessors.user(personne(admin, r)))).andExpect(status().isForbidden());
        }
    }

    @Test
    void un_autre_commerce_ne_touche_a_rien() {
        CompteDto banque = compte("Banque", TypeCompte.BANQUE, "500000", ModeReglement.VIREMENT);
        FactureFournisseurDto f = facture("50000", CategorieDepense.MARCHANDISES);
        Long commande = recue("5");
        FournisseurDto sien = fournisseur;

        commerce = nouveauCommerce();
        assertThat(comptes.lister().comptes()).isEmpty();
        assertThat(factures.lister(true).factures()).isEmpty();
        assertThat(factures.lister(true).aFacturer()).isEmpty();
        assertThatThrownBy(() -> comptes.releve(banque.id(), aujourdhui, aujourdhui)).isInstanceOf(EntityNotFoundException.class);
        assertThatThrownBy(() -> factures.lire(f.id())).isInstanceOf(EntityNotFoundException.class);
        assertThatThrownBy(() -> payer(f, banque, "1000")).isInstanceOf(EntityNotFoundException.class);
        assertThatThrownBy(() -> factures.proposer(commande)).isInstanceOf(EntityNotFoundException.class);
        assertThatThrownBy(() -> factures.reprendre(new RepriseDto(List.of(commande), true))).isInstanceOf(EntityNotFoundException.class);
        fournisseur = sien;
        assertThatThrownBy(() -> facture("1000", CategorieDepense.AUTRE)).isInstanceOf(EntityNotFoundException.class);
    }

    // --- Les soldes ---------------------------------------------------------------------------

    @Test
    void le_solde_suit_les_encaissements_la_caisse_les_depenses_et_les_fournisseurs() {
        CompteDto caisse = compte("Caisse", TypeCompte.CAISSE, "100000", ModeReglement.ESPECES);
        CompteDto banque = compte("Banque", TypeCompte.BANQUE, "500000", ModeReglement.VIREMENT, ModeReglement.CHEQUE);
        caisses.ouvrir(OuvertureDto.builder().fond(new BigDecimal("20000")).build());
        encaisser(ModeReglement.ESPECES);
        encaisser(ModeReglement.CHEQUE);
        assertThat(solde(caisse)).isEqualByComparingTo("105000");
        assertThat(solde(banque)).isEqualByComparingTo("505000");

        // A la banque, l'argent change de compte. Au coffre, il reste dans la caisse du commerce.
        verser("10000", ModeReglement.ESPECES, DestinationVersement.BANQUE);
        verser("3000", ModeReglement.ESPECES, DestinationVersement.COFFRE);
        // Le cheque etait deja compte a la banque : le deposer ne le compte pas deux fois.
        verser("5000", ModeReglement.CHEQUE, DestinationVersement.BANQUE);
        caisses.enregistrerMouvement(MouvementDto.builder().type(TypeMouvementCaisse.SORTIE).mode(ModeReglement.ESPECES)
                .montant(new BigDecimal("2000")).motif("Taxi").categorie("Transport").build());
        assertThat(solde(caisse)).isEqualByComparingTo("93000");
        assertThat(solde(banque)).isEqualByComparingTo("515000");

        jdbc.update("update entreprise set fiscalite_active = true where id = ?", commerce);
        depenses.enregistrer(null, depense("40000", ModeReglement.VIREMENT, null));
        // Le compte choisi l'emporte sur celui du moyen de paiement.
        depenses.enregistrer(null, depense("1000", ModeReglement.ESPECES, banque.id()));
        payer(facture("50000", CategorieDepense.MARCHANDISES), banque, "30000");
        noter(TypeOperation.TRANSFERT, banque, caisse, "7000");
        noter(TypeOperation.APPORT, caisse, null, "1000");
        noter(TypeOperation.RETRAIT, caisse, null, "500");
        noter(TypeOperation.ETAT, banque, null, "4000");
        noter(TypeOperation.AJUSTEMENT, caisse, null, "-100");
        assertThat(solde(caisse)).isEqualByComparingTo("100400");
        assertThat(solde(banque)).isEqualByComparingTo("433000");
        assertThat(comptes.lister().total()).isEqualByComparingTo("533400");
        assertThat(comptes.lister().sansCompte()).isEmpty();

        ReleveDto releve = comptes.releve(banque.id(), aujourdhui, aujourdhui);
        assertThat(releve.soldeDebut()).isEqualByComparingTo("500000");
        assertThat(releve.soldeFin()).isEqualByComparingTo("433000");
        assertThat(releve.soldeDebut().add(releve.entrees()).subtract(releve.sorties())).isEqualByComparingTo(releve.soldeFin());
        assertThat(releve.lignes()).filteredOn(l -> l.nature() == TresorerieDtos.Nature.VERSEMENT).hasSize(1);
        assertThat(releve.lignes().get(releve.lignes().size() - 1).solde()).isEqualByComparingTo("433000");
    }

    @Test
    void les_salaires_verses_et_les_avances_sortent_de_leur_compte() {
        CompteDto momo = compte("Orange Money", TypeCompte.MOBILE_MONEY, "300000", ModeReglement.MOBILE_MONEY);
        Long employe = jdbc.queryForObject("insert into employe (id_entreprise, matricule, nom, sexe, embauche, creation_date) "
                + "values (?, 'E1', 'Kamga', 'F', ?, now()) returning id", Long.class, commerce, aujourdhui.minusYears(1));
        Long periode = jdbc.queryForObject("insert into periode_paie (id_entreprise, mois, statut, creation_date) values (?, ?, 'VALIDEE', now()) returning id",
                Long.class, commerce, aujourdhui.withDayOfMonth(1));
        jdbc.update("insert into bulletin_paie (id_periode, id_employe, matricule, nom, embauche, heures_hebdo, jours_ouvrables, jours_payes, "
                + "salaire_base, brut, brut_taxable, base_cnps, retenues, charges_patronales, avances, net_a_payer, verse_le, verse_moyen, creation_date) "
                + "values (?, ?, 'E1', 'Kamga', ?, 40, 26, 26, 100000, 100000, 100000, 100000, 9700, 12600, 0, 90300, ?, 'MOBILE_MONEY', now())",
                periode, employe, aujourdhui.minusYears(1), aujourdhui);
        jdbc.update("insert into avance_salaire (id_employe, type, versee_le, montant, mensualite, moyen, annulee, creation_date) values "
                + "(?, 'ACOMPTE', ?, 10000, 10000, 'MOBILE_MONEY', false, now()), (?, 'ACOMPTE', ?, 7000, 7000, 'MOBILE_MONEY', true, now())",
                employe, aujourdhui, employe, aujourdhui);
        assertThat(solde(momo)).isEqualByComparingTo("199700");
    }

    @Test
    void l_ecart_d_un_tiroir_valide_corrige_la_caisse() {
        CompteDto caisse = compte("Caisse", TypeCompte.CAISSE, "50000", ModeReglement.ESPECES);
        Long tiroir = caisses.ouvrir(OuvertureDto.builder().fond(new BigDecimal("10000")).build()).getId();
        caisses.cloturer(ClotureDto.builder().especes(new BigDecimal("8500")).build());
        assertThat(solde(caisse)).isEqualByComparingTo("50000");
        connecte(admin + 1);
        caisses.valider(tiroir, ValidationDto.builder().especes(new BigDecimal("8500")).observation("Erreur de monnaie").build());
        assertThat(solde(caisse)).isEqualByComparingTo("48500");
    }

    @Test
    void ce_qui_precede_le_premier_jour_suivi_est_deja_dans_le_solde_de_depart() {
        Long f = encaisser(ModeReglement.ESPECES);
        jdbc.update("update reglement set date_reglement = now() - interval '3 days' where id_facture = ?", f);
        CompteDto caisse = compte("Caisse", TypeCompte.CAISSE, "80000", ModeReglement.ESPECES);
        assertThat(solde(caisse)).isEqualByComparingTo("80000");
        // Le compte est suivi depuis plus tot : la vente y entre, et l'affectation l'a suivi.
        comptes.enregistrer(caisse.id(), new CompteDto(null, "Caisse", TypeCompte.CAISSE, null, new BigDecimal("80000"), aujourdhui.minusDays(5),
                false, List.of(ModeReglement.ESPECES), null));
        assertThat(solde(caisse)).isEqualByComparingTo("85000");
        assertThat(comptes.releve(caisse.id(), aujourdhui, aujourdhui).soldeDebut()).isEqualByComparingTo("85000");
    }

    @Test
    void changer_de_compte_ne_reecrit_pas_le_passe() {
        CompteDto orange = compteDepuis("Orange", TypeCompte.MOBILE_MONEY, "0", aujourdhui.minusDays(5), ModeReglement.MOBILE_MONEY);
        Long hier = encaisser(ModeReglement.MOBILE_MONEY);
        jdbc.update("update reglement set date_reglement = now() - interval '2 days' where id_facture = ?", hier);
        CompteDto mtn = compteDepuis("MTN", TypeCompte.MOBILE_MONEY, "0", aujourdhui.minusDays(5), ModeReglement.MOBILE_MONEY);
        encaisser(ModeReglement.MOBILE_MONEY);
        assertThat(solde(orange)).isEqualByComparingTo("5000");
        assertThat(solde(mtn)).isEqualByComparingTo("5000");
        assertThat(comptes.lister().comptes().get(0).recoit()).isEmpty();
    }

    @Test
    void l_argent_sans_compte_se_signale() {
        compte("Caisse", TypeCompte.CAISSE, "0", ModeReglement.ESPECES);
        encaisser(ModeReglement.MOBILE_MONEY);
        assertThat(comptes.lister().sansCompte()).singleElement().satisfies(s -> {
            assertThat(s.moyen()).isEqualTo(ModeReglement.MOBILE_MONEY);
            assertThat(s.entrees()).isEqualByComparingTo("5000");
        });
    }

    @Test
    void un_compte_ne_se_ferme_que_vide() {
        CompteDto a = compte("A", TypeCompte.BANQUE, "1000");
        CompteDto b = compte("B", TypeCompte.BANQUE, "0");
        assertThatThrownBy(() -> comptes.fermer(a.id(), true)).isInstanceOf(InvalidEntityException.class);
        noter(TypeOperation.TRANSFERT, a, b, "1000");
        comptes.fermer(a.id(), true);
        assertThatThrownBy(() -> noter(TypeOperation.APPORT, a, null, "1")).isInstanceOf(InvalidEntityException.class);
        assertThatThrownBy(() -> compte("b", TypeCompte.BANQUE, "0")).hasMessageContaining("déjà un compte");
    }

    // --- Les factures -------------------------------------------------------------------------

    @Test
    void la_marchandise_recue_se_propose_a_facturer_reception_apres_reception() {
        Long commande = recue("6", "10");
        assertThat(factures.lister(false).aFacturer()).singleElement().satisfies(a -> assertThat(a.montant()).isEqualByComparingTo("4800"));
        // Le fournisseur a fait une remise : le recu est couvert quand meme.
        FactureFournisseurDto premiere = facturer(commande, "4500", "F-1");
        assertThat(factures.lister(false).aFacturer()).isEmpty();
        commandes.mettreAJourEtat(commande, EtatCommande.LIVREE);
        assertThat(factures.lister(false).aFacturer()).singleElement().satisfies(a -> assertThat(a.montant()).isEqualByComparingTo("3200"));
        facturer(commande, "3200", "F-2");
        assertThatThrownBy(() -> facturer(commande, "100", "F-3")).hasMessageContaining("déjà entièrement facturée");
        assertThat(factures.lister(false).du()).isEqualByComparingTo("7700");
        // Supprimer la facture remet la marchandise a facturer.
        factures.supprimer(premiere.id());
        assertThat(factures.lister(false).nonFacture()).isEqualByComparingTo("4800");
    }

    @Test
    void une_commande_payee_d_avance_ne_se_propose_plus_a_la_reception() {
        Long commande = commander("10");
        assertThat(factures.lister(false).aFacturer()).isEmpty();
        facturer(commande, "8000", "PRO-1");
        commandes.mettreAJourEtat(commande, EtatCommande.LIVREE);
        assertThat(factures.lister(false).aFacturer()).isEmpty();
    }

    @Test
    void les_anciennes_commandes_se_reprennent_payees_ou_dues() {
        CompteDto banque = compte("Banque", TypeCompte.BANQUE, "100000", ModeReglement.VIREMENT);
        Long payee = recue("5");
        Long due = recue("10");
        factures.reprendre(new RepriseDto(List.of(payee), true));
        var vue = factures.reprendre(new RepriseDto(List.of(due), false));
        assertThat(vue.aFacturer()).isEmpty();
        assertThat(vue.du()).isEqualByComparingTo("8000");
        assertThat(vue.factures()).singleElement().satisfies(f -> assertThat(f.idCommande()).isEqualTo(due));
        assertThat(factures.lister(true).factures()).hasSize(2);
        assertThat(solde(banque)).isEqualByComparingTo("100000");
        assertThatThrownBy(() -> factures.reprendre(new RepriseDto(List.of(payee), true))).isInstanceOf(InvalidEntityException.class);
    }

    @Test
    void une_facture_se_paie_en_plusieurs_fois_jamais_trop() {
        CompteDto banque = compte("Banque", TypeCompte.BANQUE, "100000", ModeReglement.VIREMENT);
        FactureFournisseurDto f = facture("50000", CategorieDepense.MARCHANDISES);
        assertThat(f.etat()).isEqualTo(EtatFactureFournisseur.A_PAYER);
        f = payer(f, banque, "20000");
        assertThat(f.etat()).isEqualTo(EtatFactureFournisseur.PARTIELLE);
        assertThat(f.reste()).isEqualByComparingTo("30000");
        FactureFournisseurDto enCours = f;
        assertThatThrownBy(() -> payer(enCours, banque, "30001")).hasMessageContaining("30000");
        assertThatThrownBy(() -> factures.supprimer(enCours.id())).isInstanceOf(InvalidEntityException.class);
        f = payer(f, banque, "30000");
        assertThat(f.etat()).isEqualTo(EtatFactureFournisseur.PAYEE);
        assertThat(factures.lister(false).factures()).isEmpty();
        f = factures.retirerPaiement(f.id(), f.reglements().get(0).id());
        assertThat(f.reste()).isEqualByComparingTo("20000");
        assertThat(solde(banque)).isEqualByComparingTo("70000");
        // Une caisse paie en especes, une banque non.
        assertThatThrownBy(() -> factures.payer(enCours.id(), paiement(banque, "1000", ModeReglement.ESPECES, null, true)))
                .hasMessageContaining("On ne paie pas ainsi");
    }

    @Test
    void la_meme_facture_ne_se_note_pas_deux_fois_et_le_retard_se_voit() {
        FactureFournisseurDto f = factures.enregistrer(null, saisie(null, "1000", "0", CategorieDepense.AUTRE, RetenueSource.AUCUNE, "A-7",
                aujourdhui.minusDays(10), aujourdhui.minusDays(1)));
        assertThat(f.etat()).isEqualTo(EtatFactureFournisseur.EN_RETARD);
        assertThat(factures.lister(false).enRetard()).isEqualByComparingTo("1000");
        assertThatThrownBy(() -> factures.enregistrer(null, saisie(null, "900", "0", CategorieDepense.AUTRE, RetenueSource.AUCUNE, "a-7",
                aujourdhui, null))).hasMessageContaining("déjà notée");
    }

    @Test
    void payer_au_tiroir_sort_l_argent_une_seule_fois() {
        CompteDto caisse = compte("Caisse", TypeCompte.CAISSE, "60000", ModeReglement.ESPECES);
        Long tiroir = caisses.ouvrir(OuvertureDto.builder().fond(new BigDecimal("20000")).build()).getId();
        FactureFournisseurDto f = facture("30000", CategorieDepense.MARCHANDISES);
        assertThatThrownBy(() -> factures.payer(f.id(), paiement(caisse, "25000", ModeReglement.ESPECES, tiroir, false)))
                .hasMessageContaining("ne contient pas autant");
        FactureFournisseurDto payee = factures.payer(f.id(), paiement(caisse, "15000", ModeReglement.ESPECES, tiroir, false));
        assertThat(solde(caisse)).isEqualByComparingTo("45000");
        Long mouvement = jdbc.queryForObject("select id from mouvement_caisse where id_session_caisse = ?", Long.class, tiroir);
        assertThatThrownBy(() -> caisses.supprimerMouvement(mouvement)).hasMessageContaining("facture fournisseur");
        factures.retirerPaiement(f.id(), payee.reglements().get(0).id());
        assertThat(jdbc.queryForObject("select count(*) from mouvement_caisse where id_session_caisse = ?", Long.class, tiroir)).isZero();
        assertThat(solde(caisse)).isEqualByComparingTo("60000");

        FactureFournisseurDto encore = factures.payer(f.id(), paiement(caisse, "15000", ModeReglement.ESPECES, tiroir, false));
        caisses.cloturer(ClotureDto.builder().especes(new BigDecimal("5000")).build());
        assertThatThrownBy(() -> factures.retirerPaiement(f.id(), encore.reglements().get(0).id())).hasMessageContaining("clôturée");
    }

    // --- Le Code des impots -------------------------------------------------------------------

    @Test
    void au_reel_les_especes_a_partir_de_100_000_se_confirment_et_perdent_la_tva() {
        auReel(CentreImpots.LOCAL, RegimeFiscal.REEL);
        CompteDto caisse = compte("Caisse", TypeCompte.CAISSE, "900000", ModeReglement.ESPECES);
        FactureFournisseurDto f = factures.enregistrer(null, saisie(null, "119250", "19250", CategorieDepense.MARCHANDISES, RetenueSource.AUCUNE,
                "F-1", aujourdhui, null));
        assertThat(tvaRecuperable(f)).isEqualByComparingTo("19250");
        // Meme en plusieurs fois : la loi regarde l'operation.
        assertThatThrownBy(() -> payer(f, caisse, "50000")).hasMessageContaining("100 000 F");
        FactureFournisseurDto payee = factures.payer(f.id(), paiement(caisse, "50000", ModeReglement.ESPECES, null, true));
        assertThat(payee.alertes()).anyMatch(a -> a.contains("espèces"));
        assertThat(tvaRecuperable(f)).isEqualByComparingTo("0");
        factures.retirerPaiement(f.id(), payee.reglements().get(0).id());
        assertThat(tvaRecuperable(f)).isEqualByComparingTo("19250");
        payer(factures.enregistrer(null, saisie(null, "99999", "0", CategorieDepense.MARCHANDISES, RetenueSource.AUCUNE, "F-2", aujourdhui, null)),
                caisse, "99999");
    }

    @Test
    void a_l_igs_les_especes_ne_demandent_pas_de_confirmation() {
        auReel(CentreImpots.LOCAL, RegimeFiscal.IGS);
        CompteDto caisse = compte("Caisse", TypeCompte.CAISSE, "900000", ModeReglement.ESPECES);
        assertThat(payer(facture("200000", CategorieDepense.MARCHANDISES), caisse, "200000").alertes()).isEmpty();
    }

    @Test
    void la_tva_d_un_service_attend_le_paiement() {
        auReel(CentreImpots.LOCAL, RegimeFiscal.REEL);
        CompteDto banque = compte("Banque", TypeCompte.BANQUE, "900000", ModeReglement.VIREMENT);
        FactureFournisseurDto f = factures.enregistrer(null, saisie(null, "119250", "19250", CategorieDepense.PUBLICITE, RetenueSource.AUCUNE,
                "P-1", aujourdhui, null));
        assertThat(tvaRecuperable(f)).isEqualByComparingTo("0");
        payer(f, banque, "100000");
        assertThat(tvaRecuperable(f)).isEqualByComparingTo("0");
        payer(f, banque, "19250");
        assertThat(tvaRecuperable(f)).isEqualByComparingTo("19250");
        // Changer les reglages relit toutes les depenses sans perdre cette regle.
        auReel(CentreImpots.LOCAL, RegimeFiscal.REEL);
        assertThat(tvaRecuperable(f)).isEqualByComparingTo("19250");
    }

    @Test
    void la_retenue_sur_loyer_se_garde_puis_se_verse_aux_impots() {
        CompteDto banque = compte("Banque", TypeCompte.BANQUE, "900000", ModeReglement.VIREMENT);
        FactureFournisseurDto f = factures.enregistrer(null, saisie(null, "200000", "0", CategorieDepense.LOYER, RetenueSource.LOYER, null,
                aujourdhui, null));
        assertThat(f.montantRetenue()).isEqualByComparingTo("20000");
        assertThat(f.reste()).isEqualByComparingTo("180000");
        assertThat(factures.lister(false).retenues()).isEmpty();
        payer(f, banque, "90000");
        LocalDate mois = aujourdhui.withDayOfMonth(1);
        assertThat(factures.lister(false).retenues()).singleElement().satisfies(r -> {
            assertThat(r.reste()).isEqualByComparingTo("10000");
            assertThat(r.echeance()).isEqualTo(mois.plusMonths(1).withDayOfMonth(15));
        });
        factures.reverser(new ReversementDto(RetenueSource.LOYER, mois, banque.id(), aujourdhui, "Q-1"));
        assertThat(factures.lister(false).retenues()).isEmpty();
        payer(f, banque, "90000");
        assertThat(factures.lister(false).retenues()).singleElement().satisfies(r -> assertThat(r.reste()).isEqualByComparingTo("10000"));
        factures.reverser(new ReversementDto(RetenueSource.LOYER, mois, banque.id(), aujourdhui, null));
        assertThatThrownBy(() -> factures.reverser(new ReversementDto(RetenueSource.LOYER, mois, banque.id(), aujourdhui, null)))
                .isInstanceOf(InvalidEntityException.class);
        // Au bout du compte, le loyer entier est sorti : 180 000 au bailleur, 20 000 aux impots.
        assertThat(solde(banque)).isEqualByComparingTo("700000");
        assertThatThrownBy(() -> factures.enregistrer(f.id(), saisie(null, "200000", "0", CategorieDepense.LOYER, RetenueSource.AUCUNE, null, aujourdhui, null)))
                .hasMessageContaining("retenue");
    }

    @Test
    void les_honoraires_se_retiennent_hors_taxe_et_seulement_au_bon_centre() {
        auReel(CentreImpots.MOYENNES, RegimeFiscal.REEL);
        assertThat(factures.enregistrer(null, saisie(null, "119250", "19250", CategorieDepense.HONORAIRES, RetenueSource.HONORAIRES, "H-1", aujourdhui, null))
                .montantRetenue()).isEqualByComparingTo("5500");
        assertThat(factures.enregistrer(null, saisie(null, "50000", "0", CategorieDepense.HONORAIRES, RetenueSource.AUCUNE, "H-2", aujourdhui, null))
                .alertes()).anyMatch(a -> a.contains("5,5 %"));
        assertThat(factures.lister(false).honorairesARetenir()).isTrue();
        auReel(CentreImpots.LOCAL, RegimeFiscal.REEL);
        assertThat(factures.lister(false).honorairesARetenir()).isFalse();
    }

    @Test
    void le_bilan_compte_la_facture_une_fois_et_le_precompte_a_part() {
        auReel(CentreImpots.LOCAL, RegimeFiscal.REEL);
        compte("Caisse", TypeCompte.CAISSE, "90000", ModeReglement.ESPECES);
        Long tiroir = caisses.ouvrir(OuvertureDto.builder().fond(new BigDecimal("50000")).build()).getId();
        FactureFournisseurDto f = facture("30000", CategorieDepense.ENTRETIEN);
        factures.payer(f.id(), paiement(comptes.lister().comptes().get(0), "30000", ModeReglement.ESPECES, tiroir, false));
        BilanDto bilan = bilans.dresser(PeriodeBilan.MOIS, aujourdhui);
        assertThat(bilan.postes()).filteredOn(p -> p.montant() != null && p.montant().abs().compareTo(new BigDecimal("30000")) == 0
                && (p.code().startsWith("DEPENSE_") || p.code().contains("CAISSE"))).hasSize(1);

        FactureFournisseurDto avec = factures.enregistrer(null, new FactureFournisseurDto(null, fournisseur.getId(), null, null, null, "I-1", aujourdhui, null,
                CategorieDepense.MARCHANDISES, null, new BigDecimal("110000"), null, new BigDecimal("10000"), null, false, null, null, null, null,
                false, null, null, null, null));
        assertThat(factures.lister(false).precompteAnnee()).isEqualByComparingTo("10000");
        assertThat(jdbc.queryForObject("select montant_ttc from depense where id_facture_fournisseur = ?", BigDecimal.class, avec.id())).isEqualByComparingTo("100000");
        // La depense nee d'une facture se corrige depuis la facture.
        Long depense = jdbc.queryForObject("select id from depense where id_facture_fournisseur = ?", Long.class, avec.id());
        assertThatThrownBy(() -> depenses.supprimer(depense)).hasMessageContaining("facture fournisseur");
    }

    // --- Les outils ---------------------------------------------------------------------------

    private BigDecimal solde(CompteDto c) {
        return comptes.lister().comptes().stream().filter(x -> x.id().equals(c.id())).findFirst().orElseThrow().solde();
    }

    private BigDecimal tvaRecuperable(FactureFournisseurDto f) {
        return jdbc.queryForObject("select tva_deductible from depense where id_facture_fournisseur = ?", BigDecimal.class, f.id());
    }

    private CompteDto compte(String nom, TypeCompte type, String solde, ModeReglement... recoit) {
        return compteDepuis(nom, type, solde, aujourdhui, recoit);
    }

    private CompteDto compteDepuis(String nom, TypeCompte type, String solde, LocalDate depuis, ModeReglement... recoit) {
        return comptes.enregistrer(null, new CompteDto(null, nom, type, null, new BigDecimal(solde), depuis, false, List.of(recoit), null));
    }

    private void noter(TypeOperation type, CompteDto de, CompteDto vers, String montant) {
        comptes.noter(new OperationDto(null, type, aujourdhui, de.id(), vers == null ? null : vers.id(), new BigDecimal(montant), "essai", null));
    }

    private FactureFournisseurDto facture(String ttc, CategorieDepense categorie) {
        return factures.enregistrer(null, saisie(null, ttc, "0", categorie, RetenueSource.AUCUNE, null, aujourdhui, null));
    }

    private FactureFournisseurDto facturer(Long commande, String ttc, String numero) {
        return factures.enregistrer(null, saisie(commande, ttc, "0", CategorieDepense.MARCHANDISES, RetenueSource.AUCUNE, numero, aujourdhui, null));
    }

    private FactureFournisseurDto saisie(Long commande, String ttc, String tva, CategorieDepense categorie, RetenueSource retenue, String numero,
                                         LocalDate jour, LocalDate echeance) {
        return new FactureFournisseurDto(null, fournisseur.getId(), null, commande, null, numero, jour, echeance, categorie, null,
                new BigDecimal(ttc), new BigDecimal(tva), null, "M012345678901A", true, retenue, null, null, null, false, null, null, null, null);
    }

    private FactureFournisseurDto payer(FactureFournisseurDto f, CompteDto c, String montant) {
        return factures.payer(f.id(), paiement(c, montant, null, null, false));
    }

    private ReglementFournisseurDto paiement(CompteDto c, String montant, ModeReglement moyen, Long session, boolean confirme) {
        return new ReglementFournisseurDto(null, c.id(), null, aujourdhui, new BigDecimal(montant), moyen, null, session, confirme, false);
    }

    private DepenseDto depense(String ttc, ModeReglement moyen, Long compte) {
        return new DepenseDto(null, aujourdhui, CategorieDepense.LOYER, null, null, null, new BigDecimal(ttc), BigDecimal.ZERO, moyen, null, false,
                null, null, null, compte, null);
    }

    private void auReel(CentreImpots centre, RegimeFiscal regime) {
        jdbc.update("update entreprise set fiscalite_active = true where id = ?", commerce);
        fiscalite.regler(new ReglagesFiscauxDto(false, regime, ActiviteFiscale.COMMERCE, centre, true, false, false, false,
                aujourdhui.withDayOfMonth(1), BigDecimal.ZERO, BigDecimal.ZERO, null));
    }

    /** Une vente de 5 000, encaissee par ce moyen ; rend sa facture. */
    private Long encaisser(ModeReglement mode) {
        Long v = ventes.save(VenteDto.builder().code("V-" + UUID.randomUUID()).ligneVente(List.of(LigneVenteDto.builder()
                .article(ArticleDto.builder().Id(article).build()).quantite(BigDecimal.ONE).build())).build()).getId();
        Long f = facturesClients.emettre(v).getId();
        facturesClients.regler(f, ReglementDto.builder().montant(new BigDecimal("5000")).mode(mode).build());
        return f;
    }

    private void verser(String montant, ModeReglement mode, DestinationVersement ou) {
        caisses.enregistrerMouvement(MouvementDto.builder().type(TypeMouvementCaisse.VERSEMENT).mode(mode).montant(new BigDecimal(montant))
                .motif("Versement").destination(ou).build());
    }

    private Long recue(String quantite) {
        return recue(quantite, quantite);
    }

    private Long recue(String quantite, String commandee) {
        Long id = commander(commandee);
        LigneReceptionDto r = new LigneReceptionDto();
        r.setIdLigne(commandes.lignes(id).get(0).getId());
        r.setQuantite(new BigDecimal(quantite));
        commandes.recevoir(id, List.of(r));
        return id;
    }

    /** Une commande passee, a 800 F l'unite. */
    private Long commander(String quantite) {
        Long id = commandes.save(CommandeFourDto.builder().code("CF-" + UUID.randomUUID()).fournisseur(fournisseur)
                .ligneCmndeFournisseur(List.of(LigneCmndeFournisseurDto.builder().article(ArticleDto.builder().Id(article).build())
                        .quantite(new BigDecimal(quantite)).prixUnitaire(new BigDecimal("800")).build())).build()).getId();
        commandes.mettreAJourEtat(id, EtatCommande.VALIDEE);
        return id;
    }

    private Long nouveauCommerce() {
        Long id = sansCaisseObligatoire(entreprises.save(EntrepriseDto.builder().nom("Comptes " + UUID.randomUUID())
                .registreCommerce("RC-" + UUID.randomUUID()).email(UUID.randomUUID() + "@exemple.test").tel("690000000").build())).getId();
        commerce = id;
        connecte(admin);
        return id;
    }

    private void connecte(Long id) {
        UserDetailsImpl u = personne(id, ERole.ROLE_ADMIN);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(u, null, u.getAuthorities()));
    }

    private Long nouvelArticle() {
        CategoryDto rayon = categories.save(CategoryDto.builder().codeCategorie("CAT-" + UUID.randomUUID()).designation("Outils").build());
        Long id = articles.save(ArticleDto.builder().codeArticle("ART-" + UUID.randomUUID()).designation("Marteau")
                .prixUnitaireHt(new BigDecimal("5000")).tauxTva(BigDecimal.ZERO).category(rayon).build()).getId();
        article = id;
        jdbc.update("insert into mvt_stk (id_article, id_entreprise, id_site, quantite, type_mvt, date_mvt, creation_date) "
                + "values (?, ?, (select min(id) from site where id_entreprise = ?), 1000, 0, now(), now())", id, commerce, commerce);
        return id;
    }

    private FournisseurDto nouveauFournisseur() {
        return fournisseurs.save(FournisseurDto.builder().nom("Grossiste " + UUID.randomUUID()).prenom("X")
                .mail(UUID.randomUUID() + "@exemple.test").tel("690000000").build());
    }

    private UserDetailsImpl personne(Long id, ERole role) {
        return new UserDetailsImpl(id, "testeur", "testeur@exemple.cm", "x", commerce, List.of(new SimpleGrantedAuthority(role.name())));
    }
}
