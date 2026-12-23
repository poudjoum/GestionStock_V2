package com.jumpy.tech.gestionstock.gestiondestock.exception;

public enum ErrorCodes {
    ARTICLE_NOT_FOUND(1000),
    ARTICLE_NOT_VALID(1100),
    CATEGORY_NOT_FOUND(2000),
    CATEGORY_NOT_VALID(2100),
    CLIENT_NOT_FOUND(3000),
    CLIENT_NOT_VALID(3100),
    COMMANDE_CLIENT_NOT_FOUND(4000),
    COMMANDE_CLIENT_NOT_VALID(4100),
    COMMANDE_FOURNISSEUR_NOT_FOUND(5000),
    COMMANDE_FOURNISSEUR_NOT_VALID(5100),
    ENTREPRISE_NOT_FOUND(6000),
    ENTREPRISE_NOT_VALID(6100),
    FOURNISSEUR_NOT_FOUND(7000),
    FOURNISSEUR_NOT_VALID(7100),
    LIGNE_COMMANDE_CLIENT_NOT_FOUND(8000),
    LIGNE_COMMANDE_CLIENT_NOT_VALID(8100),
    LIGNE_COMMANDE_FOURNISSEUR_NOT_FOUND(9000),
    LIGNE_COMMANDE_FOURNISSEUR_NOT_VALID(9100),
    LIGNE_VENTE_NOT_FOUND(10000),
    LIGNE_VENTE_NOT_VALID(10100),
    MVT_STK_NOT_FOUND(11000),
    MVT_STK_NOT_VALID(11100),
    // Une sortie qui depasse ce qui reste en magasin. Ce n'est pas une donnee mal formee mais un
    // refus metier, et le client a besoin de le distinguer pour le dire a l'operateur.
    STOCK_INSUFFISANT(11200),
    UTILISATEUR_NOT_FOUND(12000),
    UTILISATEUR_NOT_VALID(12100),
    VENTE_NOT_FOUND(13000),
    VENTE_NOT_VALID(13100),
    ROLES_NOT_FOUND(14000),
    ROLES_NOT_VALIDE(14500),

    // Le fichier d'import lui-meme est inexploitable : absent, vide, illisible, ou ses colonnes
    // ne sont pas celles du modele. Distinct des lignes refusees, qui sont un resultat normal
    // rendu dans le rapport et non une erreur.
    IMPORT_NOT_VALID(15000),
    INVENTAIRE_NOT_FOUND(16000),
    INVENTAIRE_NOT_VALID(16100),
    FIDELITE_NOT_FOUND(17000),
    FIDELITE_NOT_VALID(17100),
    BON_ACHAT_NOT_FOUND(17200),
    BON_ACHAT_NOT_VALID(17300),
    CAMPAGNE_NOT_FOUND(18000),
    CAMPAGNE_NOT_VALID(18100),
    CONDITIONNEMENT_NOT_FOUND(19000),
    CONDITIONNEMENT_NOT_VALID(19100),
    CODE_BARRES_NOT_FOUND(19200),
    CODE_BARRES_NOT_VALID(19300),
    SITE_NOT_FOUND(20000),
    SITE_NOT_VALID(20100),
    TRANSFERT_NOT_FOUND(20200),
    TRANSFERT_NOT_VALID(20300),
    LOT_NOT_FOUND(21000),
    /** Un commerce inscrit par lui-meme, pas encore active par l'editeur : il ne vend pas encore. */
    COMMERCE_EN_ATTENTE(22000),
    ABONNEMENT_NOT_VALID(22100),
    /** Le mot de passe est juste, mais la porte est fermee : compte desactive, commerce suspendu ou echu. */
    ACCES_FERME(22200),
    INSCRIPTION_NOT_VALID(22300),
    /** Trop d'inscriptions depuis la meme adresse : un robot plutot qu'un commercant. */
    INSCRIPTIONS_TROP_NOMBREUSES(22400),
    /** Trop d'echecs de connexion : le compte ou le poste est freine un quart d'heure. */
    TROP_DE_TENTATIVES(22500),
    SESSION_CAISSE_NOT_FOUND(23000),
    SESSION_CAISSE_NOT_VALID(23100),
    PAIEMENT_XEN_NOT_FOUND(24000),
    PAIEMENT_XEN_NOT_VALID(24100),
    /** Xen ne repond pas : rien n'est perdu, on reessaie. */
    XEN_INJOIGNABLE(24200),
    /** L'option RH et paie n'est pas ouverte a ce commerce. */
    RH_PAIE_FERMEE(25000),
    EMPLOYE_NOT_FOUND(25100),
    EMPLOYE_NOT_VALID(25200),
    PAIE_NOT_FOUND(25300),
    PAIE_NOT_VALID(25400),
    /** L'option Impots et bilans n'est pas ouverte a ce commerce. */
    FISCALITE_FERMEE(26000),
    DEPENSE_NOT_FOUND(26100),
    DEPENSE_NOT_VALID(26200),
    DECLARATION_NOT_FOUND(26300),
    DECLARATION_NOT_VALID(26400),
    COMPTE_NOT_FOUND(27000),
    COMPTE_NOT_VALID(27100),
    FACTURE_FOURNISSEUR_NOT_FOUND(27200),
    FACTURE_FOURNISSEUR_NOT_VALID(27300)

    ;

    private int code;
    ErrorCodes(int code){
        this.code=code;
    }
    public int getCode() {
        return code;
    }
}
