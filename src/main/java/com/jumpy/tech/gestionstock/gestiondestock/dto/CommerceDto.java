package com.jumpy.tech.gestionstock.gestiondestock.dto;

import com.jumpy.tech.gestionstock.gestiondestock.entities.StatutAbonnement;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Un commerce vu depuis la plateforme : ce qu'il est, et ce qu'il fait.
 *
 * C'est la ligne du tableau de bord de l'editeur, et elle repond a deux questions dans cet ordre :
 * cet abonnement est-il en regle, et ce client se sert-il de l'outil. La seconde decide de la
 * premiere bien plus souvent qu'on ne croit — un commerce qui n'entre plus ne renouvellera pas.
 */
public record CommerceDto(
        Long id,
        String nom,
        String ville,
        String tel,
        String email,
        LocalDate abonnementEcheance,
        boolean suspendue,
        StatutAbonnement statut,
        /** Les jours qui restent avant l'echeance. Negatif quand elle est passee, nul sans abonnement. */
        Integer joursRestants,
        long comptes,
        long articles,
        long ventes,
        BigDecimal chiffreFacture,
        /** La derniere vente enregistree : le signe de vie le plus simple qui soit. */
        Instant derniereVente,
        /** Les tickets et le chiffre d'affaires HT des 30 derniers jours, et des 30 d'avant. */
        long ventes30j,
        BigDecimal chiffre30j,
        BigDecimal chiffre30jPrecedents,
        /** L'evolution du chiffre sur 30 jours, en pourcentage ; nulle sans mois precedent. */
        BigDecimal tendance,
        /** Les tickets des huit dernieres semaines glissantes, de la plus ancienne a la plus recente. */
        java.util.List<Long> semaines,
        /** Les comptes qui se sont servis de l'outil dans les 30 derniers jours. */
        long comptesActifs,
        SanteCommerce sante,
        /** Faux pour un commerce inscrit par lui-meme que l'editeur n'a pas encore active. */
        boolean activee,
        /** La formule en cours ; nulle pendant l'annee offerte. */
        com.jumpy.tech.gestionstock.gestiondestock.entities.FormuleAbonnement formule,
        /** Le jour de l'inscription. */
        Instant inscritLe,
        /** L'option RH et paie est ouverte. */
        boolean rhPaieActive,
        /** L'option Impots et bilans est ouverte. */
        boolean fiscaliteActive) {
}
