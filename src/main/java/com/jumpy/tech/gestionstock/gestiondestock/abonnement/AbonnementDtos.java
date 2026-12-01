package com.jumpy.tech.gestionstock.gestiondestock.abonnement;

import com.jumpy.tech.gestionstock.gestiondestock.entities.FormuleAbonnement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.MoyenPaiement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.PaiementAbonnement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.StatutAbonnement;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Les formes echangees autour de l'abonnement, reunies : elles ne vont pas les unes sans les autres. */
public final class AbonnementDtos {

    private AbonnementDtos() {
    }

    /**
     * L'abonnement tel que le commerce le lit : ou il en est, jusqu'a quand, combien, comment payer.
     *
     * @param joursRestants les jours avant l'echeance ; negatif quand elle est passee
     * @param finDeGrace    le dernier jour ou la porte reste ouverte apres l'echeance
     */
    public record AbonnementDto(
            StatutAbonnement statut,
            boolean activee,
            Instant inscritLe,
            LocalDate echeance,
            LocalDate finDeGrace,
            Integer joursRestants,
            FormuleAbonnement formule,
            BigDecimal prixMensuel,
            BigDecimal prixAnnuel,
            String instructionsPaiement,
            List<PaiementDto> paiements) {
    }

    /** Un paiement recu, et ce qu'il a fait de l'echeance. */
    public record PaiementDto(
            Long id,
            FormuleAbonnement formule,
            BigDecimal montant,
            MoyenPaiement moyen,
            String reference,
            LocalDate payeLe,
            LocalDate echeanceAvant,
            LocalDate echeanceApres,
            String enregistrePar) {

        public static PaiementDto de(PaiementAbonnement p) {
            return new PaiementDto(p.getId(), p.getFormule(), p.getMontant(), p.getMoyen(), p.getReference(),
                    p.getPayeLe(), p.getEcheanceAvant(), p.getEcheanceApres(), p.getEnregistrePar());
        }
    }

    /** Ce que l'editeur saisit quand un paiement lui parvient. Sans date, il est du jour. */
    public record NouveauPaiementDto(
            FormuleAbonnement formule,
            BigDecimal montant,
            MoyenPaiement moyen,
            String reference,
            LocalDate payeLe) {
    }

    /** Les reglages de la plateforme : tarifs et facon de payer. */
    public record ReglagesDto(BigDecimal prixMensuel, BigDecimal prixAnnuel, String instructionsPaiement) {
    }

    /** Ce que voit celui qui s'inscrit : l'annee offerte, puis les tarifs. */
    public record TarifsDto(int moisOfferts, BigDecimal prixMensuel, BigDecimal prixAnnuel) {
    }

    /**
     * Une inscription libre : le commerce et son gerant, en champs plats.
     *
     * Plats et nommes un a un, plutot qu'une entreprise et un compte complets : ce formulaire est
     * ouvert a tous, et un objet entier laisserait glisser une echeance, une activation ou un role.
     *
     * @param siteWeb un piege a robots : le champ est cache a l'ecran, seul un automate le remplit
     */
    public record InscriptionLibreDto(
            String nomCommerce,
            String telephone,
            String ville,
            String nomGerant,
            String prenomGerant,
            String identifiant,
            String courriel,
            String motDePasse,
            String siteWeb) {
    }

    /** Ce que l'inscription a cree : de quoi se connecter aussitot. */
    public record InscriptionFaiteDto(Long idEntreprise, String nomCommerce, String identifiant, LocalDate offertJusquau) {
    }
}
