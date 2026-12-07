package com.jumpy.tech.gestionstock.gestiondestock.entities;

/**
 * Ou en est un tiroir de caisse.
 *
 * Trois temps, parce que trois personnes s'y engagent : le caissier qui encaisse, le meme qui
 * compte son tiroir en le fermant, le gerant qui recompte ce qu'on lui remet et constate l'ecart.
 */
public enum StatutSessionCaisse {

    /** Le caissier encaisse : les reglements et les mouvements s'y rattachent. */
    OUVERTE,
    /** Le caissier a compte son tiroir et remis l'argent ; le gerant n'a pas encore valide. */
    CLOTUREE,
    /** Le gerant a recompte et valide : l'ecart est fige. */
    VALIDEE
}
