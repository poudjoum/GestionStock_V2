package com.jumpy.tech.gestionstock.gestiondestock.entities;

import java.time.LocalDate;

/** Ce qu'un paiement achete : un mois ou une annee de plus. */
public enum FormuleAbonnement {

    MENSUELLE,

    ANNUELLE;

    /** L'echeance reportee d'une periode. */
    public LocalDate prolonger(LocalDate depart) {
        return this == MENSUELLE ? depart.plusMonths(1) : depart.plusYears(1);
    }
}
