package com.jumpy.tech.gestionstock.gestiondestock.xen;

/** Ou en est un paiement Xen, vu d'ici. Tout sauf EN_ATTENTE est definitif, un remboursement excepte. */
public enum StatutPaiementXen {

    /** Le QR est affiche, ou l'argent est en route. */
    EN_ATTENTE,
    /** L'argent est sur le compte Xen du commerce, et le reglement est ecrit. */
    PAYE,
    /** Retire par la caisse : si le client avait deja accepte, tout lui a ete rendu. */
    ANNULE,
    /** Personne n'a paye a temps. */
    EXPIRE,
    /** Le client a refuse (demande envoyee a son numero). */
    REFUSE,
    /** La demande n'a pas pu etre creee chez Xen : aucun QR n'a existe. */
    ECHOUE,
    /** Rendu au client apres coup, le reglement ayant ete repris. */
    REMBOURSE
}
