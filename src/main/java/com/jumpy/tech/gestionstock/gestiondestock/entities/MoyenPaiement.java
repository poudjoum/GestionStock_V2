package com.jumpy.tech.gestionstock.gestiondestock.entities;

/** Comment l'editeur a ete paye : ce que le commercant cherchera sur son releve. */
public enum MoyenPaiement {

    MOBILE_MONEY,

    VIREMENT,

    ESPECES,

    CARTE,

    /** Paye par le gerant avec son portefeuille Xen : l'echeance est reportee sans l'editeur. */
    XEN,

    AUTRE
}
