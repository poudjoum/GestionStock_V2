package com.jumpy.tech.gestionstock.gestiondestock.entities;

/** L'argent qui quitte le tiroir sans etre de la monnaie rendue. */
public enum TypeMouvementCaisse {

    /** Une depense payee depuis la caisse, avec son justificatif : transport, fournitures. */
    SORTIE,
    /** L'argent mis a l'abri : a la banque, au coffre, entre les mains du gerant. */
    VERSEMENT
}
