package com.jumpy.tech.gestionstock.gestiondestock.xen;

import com.jumpy.tech.gestionstock.gestiondestock.AbstractIntegrationTest;
import com.jumpy.tech.gestionstock.gestiondestock.abonnement.AbonnementDtos.InscriptionFaiteDto;
import com.jumpy.tech.gestionstock.gestiondestock.abonnement.AbonnementDtos.InscriptionLibreDto;
import com.jumpy.tech.gestionstock.gestiondestock.abonnement.InscriptionLibre;
import com.jumpy.tech.gestionstock.gestiondestock.dto.ArticleDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.CategoryDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.FactureDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.LigneVenteDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.MvtStkDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.ReglementDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.VenteDto;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Entreprise;
import com.jumpy.tech.gestionstock.gestiondestock.entities.FormuleAbonnement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.MoyenPaiement;
import com.jumpy.tech.gestionstock.gestiondestock.exception.AccesRefuseException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.EntityNotFoundException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import com.jumpy.tech.gestionstock.gestiondestock.repository.EntrepriseRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.PaiementAbonnementRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.PaiementXenRepository;
import com.jumpy.tech.gestionstock.gestiondestock.service.ArticleService;
import com.jumpy.tech.gestionstock.gestiondestock.service.CategoryService;
import com.jumpy.tech.gestionstock.gestiondestock.service.FactureService;
import com.jumpy.tech.gestionstock.gestiondestock.service.MvtStkService;
import com.jumpy.tech.gestionstock.gestiondestock.service.VenteService;
import com.jumpy.tech.gestionstock.gestiondestock.xen.PasserelleXen.XenException;
import com.jumpy.tech.gestionstock.gestiondestock.xen.XenDtos.PaiementXenDto;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.TestPropertySource;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Le paiement avec Xen : le reglement ne s'ecrit qu'une fois l'argent recu, et une seule fois ;
 * l'argent d'un client n'est jamais garde sans contrepartie.
 */
@Import(PaiementXenTest.XenSimule.class)
@TestPropertySource(properties = "app.xen.repriseMs=3600000")
class PaiementXenTest extends AbstractIntegrationTest {

    @Autowired
    private Faux xen;
    @Autowired
    private PaiementsXen paiementsXen;
    @Autowired
    private ComptesXen comptes;
    @Autowired
    private PaiementXenRepository paiements;
    @Autowired
    private FactureService factures;
    @Autowired
    private VenteService ventes;
    @Autowired
    private ArticleService articles;
    @Autowired
    private CategoryService categories;
    @Autowired
    private MvtStkService stock;
    @Autowired
    private InscriptionLibre inscription;
    @Autowired
    private EntrepriseRepository entreprises;
    @Autowired
    private UserDetailsService connexion;
    @Autowired
    private PaiementAbonnementRepository abonnements;
    @Autowired
    private JdbcTemplate jdbc;

    private Long commerce;

    @BeforeEach
    void unCommerceQuiEncaisseAvecXen() {
        xen.remettreAZero();
        commerce = nouveauCommerce();
        comptes.activer("690 11 22 33");
    }

    @AfterEach
    void oublier() {
        SecurityContextHolder.clearContext();
        jdbc.update("update paiement_xen set statut = 'ANNULE' where statut = 'EN_ATTENTE'");
    }

    @Test
    void le_client_paie_et_le_reglement_s_ecrit_seul() {
        FactureDto facture = facture("2443.40");
        PaiementXenDto qr = paiementsXen.demanderPourFacture(facture.getId());

        assertThat(qr.statut()).isEqualTo(StatutPaiementXen.EN_ATTENTE);
        assertThat(qr.montant()).isEqualByComparingTo("2443");
        assertThat(qr.adresse()).endsWith("/payer/" + qr.reference());
        assertThat(xen.demandes.get(0).commerce()).isEqualTo(commerce.toString());
        assertThat(paiementsXen.suivre(qr.id()).statut()).isEqualTo(StatutPaiementXen.EN_ATTENTE);
        assertThat(factures.reglements(facture.getId())).isEmpty();

        xen.clientAccepte(qr.reference());
        PaiementXenDto paye = paiementsXen.suivre(qr.id());

        assertThat(paye.statut()).isEqualTo(StatutPaiementXen.PAYE);
        assertThat(paye.numeroClient()).isEqualTo("+237677000001");
        // Le client paie des francs entiers, et la facture est soldee, centimes compris.
        assertThat(factures.findById(facture.getId()).getResteAPayer()).isEqualByComparingTo("0");
        assertThat(factures.reglements(facture.getId())).singleElement().satisfies(r -> {
            assertThat(r.getMode()).isEqualTo(ModeReglement.XEN);
            assertThat(r.getReference()).isEqualTo(qr.reference());
        });
    }

    @Test
    void rouvrir_l_ecran_rend_le_meme_qr() {
        FactureDto facture = facture("1000");
        PaiementXenDto premier = paiementsXen.demanderPourFacture(facture.getId());
        assertThat(paiementsXen.demanderPourFacture(facture.getId()).reference()).isEqualTo(premier.reference());
        assertThat(xen.demandes).hasSize(1);
    }

    @Test
    void la_caisse_et_la_reprise_ensemble_n_ecrivent_qu_un_reglement() throws Exception {
        FactureDto facture = facture("1000");
        PaiementXenDto qr = paiementsXen.demanderPourFacture(facture.getId());
        xen.clientAccepte(qr.reference());
        PaiementXen paiement = paiements.findById(qr.id()).orElseThrow();

        var fils = Executors.newFixedThreadPool(6);
        try {
            List<Callable<PaiementXen>> passages = new ArrayList<>();
            for (int i = 0; i < 12; i++) {
                passages.add(() -> paiementsXen.synchroniser(paiement));
            }
            for (var resultat : fils.invokeAll(passages)) {
                assertThat(resultat.get().getStatut()).isEqualTo(StatutPaiementXen.PAYE);
            }
        } finally {
            fils.shutdown();
        }
        assertThat(factures.reglements(facture.getId())).hasSize(1);
    }

    @Test
    void la_reprise_termine_ce_que_la_caisse_n_a_pas_vu() {
        FactureDto facture = facture("1000");
        PaiementXenDto qr = paiementsXen.demanderPourFacture(facture.getId());
        xen.clientAccepte(qr.reference());

        var connecte = SecurityContextHolder.getContext().getAuthentication();
        SecurityContextHolder.clearContext();
        paiementsXen.reprendre();
        SecurityContextHolder.getContext().setAuthentication(connecte);

        assertThat(factures.reglements(facture.getId())).hasSize(1);
    }

    @Test
    void tant_que_le_qr_est_affiche_on_n_encaisse_pas_autrement() {
        FactureDto facture = facture("1000");
        PaiementXenDto qr = paiementsXen.demanderPourFacture(facture.getId());

        assertThatThrownBy(() -> factures.regler(facture.getId(), especes("1000")))
                .isInstanceOf(InvalidEntityException.class).hasMessageContaining("QR Xen");
        assertThatThrownBy(() -> factures.annuler(facture.getId()))
                .isInstanceOf(InvalidEntityException.class).hasMessageContaining("QR Xen");

        assertThat(paiementsXen.annuler(qr.id()).statut()).isEqualTo(StatutPaiementXen.ANNULE);
        factures.regler(facture.getId(), especes("1000"));
        assertThat(factures.findById(facture.getId()).getResteAPayer()).isEqualByComparingTo("0");
    }

    @Test
    void annuler_trop_tard_garde_le_paiement() {
        FactureDto facture = facture("1000");
        PaiementXenDto qr = paiementsXen.demanderPourFacture(facture.getId());
        xen.clientAccepte(qr.reference());
        xen.encaisser(qr.reference(), new BigDecimal("1000"));

        assertThat(paiementsXen.annuler(qr.id()).statut()).isEqualTo(StatutPaiementXen.PAYE);
        assertThat(factures.reglements(facture.getId())).hasSize(1);
    }

    @Test
    void xen_muet_a_l_annulation_ne_libere_pas_la_facture() {
        FactureDto facture = facture("1000");
        PaiementXenDto qr = paiementsXen.demanderPourFacture(facture.getId());
        xen.muet = true;
        assertThatThrownBy(() -> paiementsXen.annuler(qr.id())).isInstanceOf(AccesRefuseException.class)
                .satisfies(e -> assertThat(((AccesRefuseException) e).getStatut()).isEqualTo(503));
        assertThatThrownBy(() -> factures.regler(facture.getId(), especes("1000")))
                .hasMessageContaining("QR Xen");
    }

    @Test
    void xen_muet_a_la_demande_laisse_encaisser_en_especes() {
        FactureDto facture = facture("1000");
        xen.muet = true;
        assertThatThrownBy(() -> paiementsXen.demanderPourFacture(facture.getId()))
                .isInstanceOf(AccesRefuseException.class);
        factures.regler(facture.getId(), especes("1000"));
    }

    @Test
    void l_argent_d_une_facture_deja_soldee_est_rendu() {
        FactureDto facture = facture("1000");
        PaiementXenDto qr = paiementsXen.demanderPourFacture(facture.getId());
        // Une vente hors ligne synchronisee entre-temps, par exemple.
        jdbc.update("insert into reglement (id_facture, montant, mode, date_reglement, id_entreprise, creation_date)"
                + " values (?, 1000, 'ESPECES', now(), ?, now())", facture.getId(), commerce);
        xen.clientAccepte(qr.reference());

        assertThat(paiementsXen.suivre(qr.id()).statut()).isEqualTo(StatutPaiementXen.ANNULE);
        assertThat(xen.encaisse).isEmpty();
    }

    @Test
    void un_qr_expire_laisse_la_facture_impayee() {
        FactureDto facture = facture("1000");
        PaiementXenDto qr = paiementsXen.demanderPourFacture(facture.getId());
        xen.statuts.put(qr.reference(), "EXPIRED");
        assertThat(paiementsXen.suivre(qr.id()).statut()).isEqualTo(StatutPaiementXen.EXPIRE);
        assertThat(paiementsXen.demanderPourFacture(facture.getId()).reference()).isNotEqualTo(qr.reference());
    }

    @Test
    void xen_ne_se_declare_pas_a_la_main() {
        FactureDto facture = facture("1000");
        assertThatThrownBy(() -> factures.regler(facture.getId(), ReglementDto.builder()
                .montant(new BigDecimal("1000")).mode(ModeReglement.XEN).build()))
                .isInstanceOf(InvalidEntityException.class).hasMessageContaining("tout seul");
    }

    @Test
    void reprendre_le_reglement_rembourse_le_client_ou_ne_reprend_rien() {
        FactureDto facture = facture("1000");
        PaiementXenDto qr = paiementsXen.demanderPourFacture(facture.getId());
        xen.clientAccepte(qr.reference());
        Long reglement = paiementsXen.suivre(qr.id()).idReglement();

        xen.soldeInsuffisant = true;
        assertThatThrownBy(() -> factures.supprimerReglement(facture.getId(), reglement))
                .isInstanceOf(InvalidEntityException.class).hasMessageContaining("remboursement");
        assertThat(factures.reglements(facture.getId())).hasSize(1);

        xen.soldeInsuffisant = false;
        factures.supprimerReglement(facture.getId(), reglement);
        assertThat(factures.reglements(facture.getId())).isEmpty();
        assertThat(xen.rembourse).containsEntry("+237677000001", new BigDecimal("1000"));
        assertThat(paiements.findById(qr.id()).orElseThrow().getStatut()).isEqualTo(StatutPaiementXen.REMBOURSE);
    }

    @Test
    void un_autre_commerce_ne_voit_ni_le_paiement_ni_la_facture() {
        FactureDto facture = facture("1000");
        PaiementXenDto qr = paiementsXen.demanderPourFacture(facture.getId());
        nouveauCommerce();
        assertThatThrownBy(() -> paiementsXen.suivre(qr.id())).isInstanceOf(EntityNotFoundException.class);
        assertThatThrownBy(() -> paiementsXen.annuler(qr.id())).isInstanceOf(EntityNotFoundException.class);
        assertThatThrownBy(() -> paiementsXen.demanderPourFacture(facture.getId()))
                .isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void sans_numero_de_gerant_pas_de_qr() {
        FactureDto facture = facture("1000");
        assertThat(comptes.etat().actif()).isTrue();
        comptes.desactiver();
        assertThat(comptes.etat().actif()).isFalse();
        assertThatThrownBy(() -> paiementsXen.demanderPourFacture(facture.getId()))
                .isInstanceOf(InvalidEntityException.class).hasMessageContaining("pas encore avec Xen");
        assertThatThrownBy(() -> comptes.activer("12345")).isInstanceOf(InvalidEntityException.class);
    }

    @Test
    void l_abonnement_paye_reporte_l_echeance_une_seule_fois() {
        jdbc.update("update reglages_plateforme set prix_mensuel = 15000, prix_annuel = 150000, xen_numero_editeur = '+237690000009'");
        LocalDate avant = entreprises.findById(commerce).orElseThrow().getAbonnementEcheance();

        PaiementXenDto demande = paiementsXen.demanderPourAbonnement(FormuleAbonnement.ANNUELLE, "677000001");
        assertThat(xen.demandes.get(0).commerce()).isEqualTo("editeur");
        assertThat(xen.demandes.get(0).numeroClient()).isEqualTo("+237677000001");
        xen.clientAccepte(demande.reference());
        paiementsXen.suivre(demande.id());
        paiementsXen.suivre(demande.id());
        paiementsXen.reprendre();

        Entreprise apres = entreprises.findById(commerce).orElseThrow();
        assertThat(apres.getAbonnementEcheance()).isEqualTo(avant.plusYears(1));
        assertThat(abonnements.findAllByIdEntrepriseOrderByPayeLeDescIdDesc(commerce)).singleElement().satisfies(p -> {
            assertThat(p.getMoyen()).isEqualTo(MoyenPaiement.XEN);
            assertThat(p.getMontant()).isEqualByComparingTo("150000");
            assertThat(p.getReference()).isEqualTo(demande.reference());
        });
    }

    @Test
    void une_demande_d_abonnement_dont_la_reponse_s_est_perdue_est_retrouvee_et_retiree() {
        jdbc.update("update reglages_plateforme set prix_mensuel = 15000, xen_numero_editeur = '+237690000009'");
        xen.reponsePerdue = true;
        assertThatThrownBy(() -> paiementsXen.demanderPourAbonnement(FormuleAbonnement.MENSUELLE, "677000001"))
                .isInstanceOf(AccesRefuseException.class);
        xen.reponsePerdue = false;
        PaiementXen perdu = paiements.findFirstByIdEntrepriseAndUsageAndStatut(commerce, UsageXen.ABONNEMENT,
                StatutPaiementXen.EN_ATTENTE).orElseThrow();

        jdbc.update("update paiement_xen set creation_date = now() - interval '5 minutes' where id = ?", perdu.getId());
        paiementsXen.reprendre();

        assertThat(paiements.findById(perdu.getId()).orElseThrow().getStatut()).isEqualTo(StatutPaiementXen.ANNULE);
        assertThat(xen.parCle).hasSize(1);
    }

    // --- outils -------------------------------------------------------------------------------

    private Long nouveauCommerce() {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        SecurityContextHolder.clearContext();
        InscriptionFaiteDto faite = inscription.inscrire(new InscriptionLibreDto("Boutique " + unique, "690000000", "Douala",
                "Nom", "Prenom", "gerant-" + unique, unique + "@exemple.test", "motdepasse1", null), "ip-" + unique);
        jdbc.update("update entreprise set activee = true, caisse_obligatoire = false where id = ?", faite.idEntreprise());
        UserDetails compte = connexion.loadUserByUsername(faite.identifiant());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(compte, null, compte.getAuthorities()));
        return faite.idEntreprise();
    }

    private ReglementDto especes(String montant) {
        return ReglementDto.builder().montant(new BigDecimal(montant)).mode(ModeReglement.ESPECES).build();
    }

    /** Une facture sans TVA, de ce montant. */
    private FactureDto facture(String montant) {
        CategoryDto categorie = categories.save(CategoryDto.builder()
                .codeCategorie("CAT-" + UUID.randomUUID()).designation("Divers").build());
        Long article = articles.save(ArticleDto.builder().codeArticle("ART-" + UUID.randomUUID()).designation("Article")
                .prixUnitaireHt(new BigDecimal(montant)).tauxTva(BigDecimal.ZERO).category(categorie).build()).getId();
        stock.entreeStock(MvtStkDto.builder().article(ArticleDto.builder().Id(article).build())
                .quantite(BigDecimal.TEN).build());
        VenteDto vente = ventes.save(VenteDto.builder().code("VTE-" + UUID.randomUUID())
                .ligneVente(List.of(LigneVenteDto.builder().article(ArticleDto.builder().Id(article).build())
                        .quantite(BigDecimal.ONE).prixUnitaire(new BigDecimal(montant)).build())).build());
        return factures.emettre(vente.getId());
    }

    @TestConfiguration
    static class XenSimule {
        @Bean
        @Primary
        Faux fauxXen() {
            return new Faux();
        }
    }

    /** Xen tel que son API se comporte : cles idempotentes, refus d'annuler ce qui est encaisse. */
    static class Faux implements PasserelleXen {
        final List<Demande> demandes = new ArrayList<>();
        final Map<String, String> parCle = new HashMap<>();
        final Map<String, String> statuts = new HashMap<>();
        final Map<String, BigDecimal> encaisse = new HashMap<>();
        final Map<String, BigDecimal> rembourse = new HashMap<>();
        boolean muet;
        boolean reponsePerdue;
        boolean soldeInsuffisant;

        synchronized void remettreAZero() {
            demandes.clear();
            parCle.clear();
            statuts.clear();
            encaisse.clear();
            rembourse.clear();
            muet = reponsePerdue = soldeInsuffisant = false;
        }

        synchronized void clientAccepte(String reference) {
            statuts.put(reference, "HELD");
        }

        private void repondre() {
            if (muet) {
                throw new XenException("Xen est injoignable pour le moment", false);
            }
        }

        private Etat etat(String reference) {
            String statut = statuts.get(reference);
            boolean accepte = statut.equals("HELD") || statut.equals("CAPTURED");
            return new Etat(reference, statut, accepte ? "+237677000001" : null, Instant.now().plusSeconds(600), BigDecimal.ZERO);
        }

        @Override
        public boolean active() {
            return true;
        }

        @Override
        public String adresseAPayer(String reference) {
            return "https://xen.exemple.test/payer/" + reference;
        }

        @Override
        public synchronized Etat demander(Demande demande) {
            repondre();
            String reference = parCle.computeIfAbsent(demande.cle(), cle -> {
                demandes.add(demande);
                String nouvelle = "MP-" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
                statuts.put(nouvelle, "AWAITING_AUTHORIZATION");
                return nouvelle;
            });
            if (reponsePerdue) {
                throw new XenException("Xen est injoignable pour le moment", false);
            }
            return etat(reference);
        }

        @Override
        public synchronized Etat lire(String reference) {
            repondre();
            return etat(reference);
        }

        @Override
        public synchronized Etat encaisser(String reference, BigDecimal montant) {
            repondre();
            if (!statuts.get(reference).equals("HELD") && !statuts.get(reference).equals("CAPTURED")) {
                throw new XenException("Ce paiement ne peut pas être encaissé", true);
            }
            statuts.put(reference, "CAPTURED");
            encaisse.put(reference, montant);
            return etat(reference);
        }

        @Override
        public synchronized Etat annuler(String reference) {
            repondre();
            if (statuts.get(reference).equals("CAPTURED")) {
                throw new XenException("Ce paiement est déjà encaissé", true);
            }
            statuts.put(reference, "CANCELLED");
            return etat(reference);
        }

        @Override
        public synchronized String rembourser(String cle, String commerce, String numeroClient, BigDecimal montant,
                                              String description) {
            if (soldeInsuffisant) {
                throw new XenException("Solde insuffisant", true);
            }
            rembourse.put(numeroClient, montant);
            return "PO-" + cle.substring(3, 13);
        }

        @Override
        public Compte declarer(String commerce, String nom, String numeroGerant) {
            return new Compte(nom, numeroGerant, BigDecimal.ZERO, List.of());
        }

        @Override
        public Compte releve(String commerce, int limite) {
            return new Compte("Boutique", "+237690112233", BigDecimal.ZERO, List.of());
        }
    }
}
