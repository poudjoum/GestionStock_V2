package com.jumpy.tech.gestionstock.gestiondestock.entities;

/** A quel moment un tiroir a ete compte, coupure par coupure. */
public enum MomentBilletage {

    /** Le fond remis au caissier en ouvrant. */
    OUVERTURE,
    /** Ce que le caissier compte en fermant. */
    CLOTURE,
    /** Ce que le gerant recompte en recevant l'argent. */
    RECEPTION
}
