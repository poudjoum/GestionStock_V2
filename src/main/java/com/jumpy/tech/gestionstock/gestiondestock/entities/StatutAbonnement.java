package com.jumpy.tech.gestionstock.gestiondestock.entities;

/**
 * Ou en est l'abonnement d'un commerce.
 *
 * Il ne se stocke pas : il se deduit de l'activation, de l'echeance et de la suspension, a
 * l'instant ou on le demande ({@link Entreprise#statut}). Une colonne qu'il faudrait tenir a jour
 * se desynchroniserait le jour ou personne ne passe la mettre a jour — et ce jour-la, un
 * abonnement echu resterait « actif » pour toujours.
 */
public enum StatutAbonnement {

    /** Inscrit par lui-meme, pas encore active par l'editeur : il se configure, il ne vend pas. */
    EN_ATTENTE,

    /** L'annee offerte court : aucun paiement n'a encore ete recu. */
    ESSAI,

    /** L'echeance est devant nous, ou il n'y a pas d'abonnement a faire respecter. */
    ACTIF,

    /** L'echeance est passee, mais pas de plus de sept jours : le commerce travaille, averti. */
    EN_RETARD,

    /** L'echeance et la grace sont passees : les comptes de ce commerce n'entrent plus. */
    ECHU,

    /** Ferme a la main par l'editeur, quelle que soit l'echeance. */
    SUSPENDU
}
