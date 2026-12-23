package com.jumpy.tech.gestionstock.gestiondestock.tresorerie;

/** L'argent qui bouge sans vente ni achat. Aucune de ces operations n'entre dans le benefice. */
public enum TypeOperation {
    /** D'un compte du commerce a un autre. */
    TRANSFERT,
    /** Le proprietaire remet de l'argent, ou un pret arrive. */
    APPORT,
    /** Le proprietaire en prend, ou un pret se rembourse. */
    RETRAIT,
    /** TVA, impots et cotisations verses : le bilan les compte deja, au mois ou ils sont dus. */
    ETAT,
    /** Le compte recompte ne tombe pas juste. Seul montant qui puisse etre negatif. */
    AJUSTEMENT
}
