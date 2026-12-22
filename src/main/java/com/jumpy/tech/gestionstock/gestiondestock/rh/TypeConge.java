package com.jumpy.tech.gestionstock.gestiondestock.rh;

/**
 * Une absence, et si le commerce la paie d'ordinaire. La saisie peut en decider autrement : une
 * convention maintient parfois plus que la loi.
 */
public enum TypeConge {
    ANNUEL(true),
    /** Quatorze semaines, indemnisees par la CNPS et non par le commerce. */
    MATERNITE(false),
    MALADIE(true),
    ACCIDENT(false),
    PERMISSION(true),
    SANS_SOLDE(false),
    INJUSTIFIEE(false);

    private final boolean payeParLeCommerce;

    TypeConge(boolean payeParLeCommerce) {
        this.payeParLeCommerce = payeParLeCommerce;
    }

    public boolean payeParLeCommerce() {
        return payeParLeCommerce;
    }

    /** Ces absences-la ne comptent pas comme du service : elles n'ouvrent pas de conges. */
    public boolean horsService() {
        return this == SANS_SOLDE || this == INJUSTIFIEE;
    }
}
