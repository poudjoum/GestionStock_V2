package com.jumpy.tech.gestionstock.gestiondestock.entities;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper=true)
@Entity
@Table(name="Entreprise")

public class Entreprise extends AbstractEntity{
    @Column(name="Nom")
    private String nom;
    @Column(name="Description")
    private String description;
    @Embedded
    private Adresse adresse;
    @Column(name="RegistreCommerce")
    private String registreCommerce;
    @Column(name="Email")
    private String email_Entreprise;

    @Column(name="telephone")
    private String tel;
    @Column(name="Siteweb")
    private String siteWeb;
    /**
     * Le numero d'identifiant unique aupres des impots. Il figure sur le ticket et sur la facture
     * d'une entreprise assujettie ; nul tant qu'il n'a pas ete renseigne.
     */
    @Column(name="niu", length = 30)
    private String niu;
    /**
     * Le logo, encode, tel qu'il s'imprime en tete du ticket.
     *
     * Une image et non une adresse : une URL suppose que quelqu'un l'heberge encore le jour ou
     * l'on imprime, et une caisse imprime aussi quand le reseau est tombe.
     */
    @Column(name="logo", columnDefinition = "text")
    private String logo;
    /**
     * Si l'entreprise collecte la TVA. Toutes ne le font pas : certaines la reversent aux impots
     * par declaration, d'autres n'y sont pas soumises. Quand c'est faux, aucune ligne de facture
     * ne porte de TVA, quel que soit l'article.
     */
    @Column(name="assujettie_tva", nullable = false)
    private boolean assujettieTva = true;
    /** Le taux applique par defaut aux articles qui n'en fixent pas un a eux. */
    @Column(name="taux_tva", nullable = false)
    private BigDecimal tauxTva;
    /**
     * Si l'on ne vend au comptoir, et n'encaisse especes ou cheque, qu'avec un tiroir ouvert.
     * Vrai d'office : une vente hors de tout tiroir echappe au controle du gerant. L'administrateur
     * peut le desactiver dans le controle des caisses.
     */
    @Column(name="caisse_obligatoire", nullable = false)
    private boolean caisseObligatoire = true;
    /** Au-dela de cet ecart, la validation d'un tiroir previent l'administrateur. */
    @Column(name="seuil_ecart_caisse", nullable = false)
    private BigDecimal seuilEcartCaisse = BigDecimal.ZERO;
    /** Si les tickets de ce commerce rapportent des points de fidelite. */
    @Column(name="fidelite_active", nullable = false)
    private boolean fideliteActive = true;
    /** Ce qu'il faut payer, TTC et sur un seul ticket, pour gagner un point. */
    @Column(name="montant_par_point", nullable = false)
    private BigDecimal montantParPoint = new BigDecimal("10000");
    /** Ce que vaut un point, en francs, quand le client l'echange contre un bon d'achat. */
    @Column(name="valeur_point_fcfa", nullable = false)
    private BigDecimal valeurPointFcfa = BigDecimal.ONE;
    /** Le moins de points qu'on puisse echanger d'un coup : un bon de trois francs n'a pas de sens. */
    @Column(name="points_minimum_bon", nullable = false)
    private int pointsMinimumBon = 1000;
    /** Combien de jours un bon reste valable apres son emission. */
    @Column(name="duree_validite_bon_jours", nullable = false)
    private int dureeValiditeBonJours = 90;

    /** Combien de jours avant la date d'un lot le magasin veut etre prevenu, sauf article qui en decide autrement. */
    @Column(name="delai_alerte_peremption", nullable = false)
    private int delaiAlertePeremption = 30;

    /** Combien de jours de ventes la proposition de reapprovisionnement couvre. */
    @Column(name="jours_couverture", nullable = false)
    private int joursCouverture = 15;

    /** Le resume de la semaine, chaque lundi matin, aux administrateurs et gerants. */
    @Column(name="resume_hebdo", nullable = false)
    private boolean resumeHebdo = true;

    /** Le resume de la veille, chaque matin ; a la demande. */
    @Column(name="resume_quotidien", nullable = false)
    private boolean resumeQuotidien;
    /**
     * L'echeance de l'abonnement : la fin de l'annee offerte, puis celle de la derniere periode
     * payee. Nulle pour un commerce qui n'est soumis a aucun abonnement.
     *
     * Depassee, elle laisse encore {@link #JOURS_DE_GRACE} jours : un paiement en route ne coupe
     * pas un magasin en pleine journee. Ensuite, la porte se ferme d'elle-meme.
     */
    @Column(name="abonnement_echeance")
    private java.time.LocalDate abonnementEcheance;
    /**
     * L'editeur a ouvert ce commerce a la vente.
     *
     * Un commerce inscrit par lui-meme nait ferme : son gerant peut le configurer — assistant,
     * imports, reglages —, pas encore vendre. Ceux que l'editeur cree, et ceux d'avant
     * l'inscription libre, sont actives d'office.
     */
    @Column(name="activee", nullable = false)
    private boolean activee = true;
    @Column(name="activee_le")
    private java.time.Instant activeeLe;
    /** La formule en cours. Nulle pendant l'annee offerte, avant le premier paiement. */
    @Enumerated(EnumType.STRING)
    @Column(name="formule", length = 10)
    private FormuleAbonnement formule;
    /** Le dernier rappel d'echeance envoye, « echeance/palier » : jamais deux fois le meme. */
    @Column(name="rappel_envoye", length = 30)
    private String rappelEnvoye;
    /**
     * L'acces est ferme. Suspendre plutot que supprimer : un abonnement repris retrouve son
     * magasin intact — ses ventes, son stock, ses comptes.
     */
    @Column(name="suspendue", nullable = false)
    private boolean suspendue;
    /** Quand la porte a ete fermee la derniere fois. Survit a la reprise. */
    @Column(name="suspendue_le")
    private java.time.Instant suspendueLe;
    /**
     * Le gerant a ferme l'assistant de demarrage. Il ne s'ouvre plus de lui-meme sur l'accueil,
     * mais reste joignable depuis les reglages.
     */
    @Column(name="xen_numero_gerant", length = 20)
    private String xenNumeroGerant;
    @Column(name="demarrage_masque", nullable = false)
    private boolean demarrageMasque;
    /** L'option RH et paie, que l'editeur ouvre commerce par commerce. */
    @Column(name="rh_paie_active", nullable = false)
    private boolean rhPaieActive;
    /** L'option Impots et bilans, ouverte de la meme facon et sans lien avec la precedente. */
    @Column(name="fiscalite_active", nullable = false)
    private boolean fiscaliteActive;
    @OneToMany(mappedBy="entreprise")
    private List<Utilisateur> users;

    /** Les jours ou un commerce dont l'echeance est passee travaille encore, avertis. */
    public static final int JOURS_DE_GRACE = 7;

    /**
     * Si les comptes de ce commerce peuvent encore entrer.
     *
     * Deux facons de fermer la porte, et une seule regle : la suspension decidee a la main, et
     * l'echeance depassee de plus de {@link #JOURS_DE_GRACE} jours, qui ferme d'elle-meme.
     *
     * Une echeance nulle laisse passer. C'est deliberé : les entreprises deja en base n'en ont
     * aucune, et les bloquer toutes a la seconde ou ce code arrive serait une panne generale. Un
     * commerce n'est soumis a l'abonnement qu'a partir du jour ou on lui en donne un.
     *
     * Un commerce pas encore active entre : il vient justement se configurer. Ce qu'il ne peut pas
     * encore faire — vendre, acheter, faire bouger le stock — est ferme ailleurs, route par route.
     */
    public boolean accesOuvert(java.time.LocalDate aujourdhui) {
        return !suspendue && (abonnementEcheance == null || !finDeGrace().isBefore(aujourdhui));
    }

    /** Le dernier jour ou la porte reste ouverte ; nul sans echeance. */
    public java.time.LocalDate finDeGrace() {
        return abonnementEcheance == null ? null : abonnementEcheance.plusDays(JOURS_DE_GRACE);
    }

    /**
     * Ou en est l'abonnement, deduit a l'instant et jamais stocke.
     *
     * La suspension l'emporte sur tout : c'est une decision, quand l'echeance n'est qu'une date.
     * Vient ensuite l'activation, que l'editeur n'a pas encore donnee ; puis les dates.
     */
    public StatutAbonnement statut(java.time.LocalDate aujourdhui) {
        if (suspendue) {
            return StatutAbonnement.SUSPENDU;
        }
        if (!activee) {
            return StatutAbonnement.EN_ATTENTE;
        }
        if (abonnementEcheance == null) {
            return StatutAbonnement.ACTIF;
        }
        if (finDeGrace().isBefore(aujourdhui)) {
            return StatutAbonnement.ECHU;
        }
        if (abonnementEcheance.isBefore(aujourdhui)) {
            return StatutAbonnement.EN_RETARD;
        }
        return formule == null ? StatutAbonnement.ESSAI : StatutAbonnement.ACTIF;
    }
}
