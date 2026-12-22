package com.jumpy.tech.gestionstock.gestiondestock.fiscal;

/** De quoi est faite une depense. `charge` : elle diminue le benefice du mois. */
public enum CategorieDepense {
    LOYER("Loyer", true),
    ELECTRICITE_EAU("Électricité et eau", true),
    TELEPHONE_INTERNET("Téléphone et internet", true),
    TRANSPORT("Transport et carburant", true),
    FOURNITURES("Fournitures", true),
    ENTRETIEN("Entretien et réparations", true),
    PUBLICITE("Publicité", true),
    BANQUE("Frais de banque", true),
    ASSURANCE("Assurance", true),
    HONORAIRES("Comptable, avocat, conseil", true),
    RECEPTION("Restaurant, hôtel, réception", true),
    IMPOTS("Patente et taxes locales", true),
    SALAIRES("Salaires hors GestionStock", true),
    AUTRE("Autre", true),
    /** Leur cout compte le jour ou elles sont vendues : ici, elles compteraient deux fois. */
    MARCHANDISES("Achat de marchandises", false),
    /** S'use sur plusieurs annees : l'amortissement revient au comptable. */
    MATERIEL("Matériel et équipement", false);

    private final String libelle;
    private final boolean charge;

    CategorieDepense(String libelle, boolean charge) {
        this.libelle = libelle;
        this.charge = charge;
    }

    public String libelle() {
        return libelle;
    }

    public boolean charge() {
        return charge;
    }
}
