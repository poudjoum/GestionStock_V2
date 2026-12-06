package com.jumpy.tech.gestionstock.gestiondestock.dto;

import java.util.Map;

/**
 * Ou lire chaque champ de l'article dans un classeur qui n'est pas le modele.
 *
 * Le commercant arrive avec sa propre fiche — « Désignation de l'article » en B, le prix de vente
 * dans une colonne intitulee « Fournisseur », trois lignes de titre au-dessus. Plutot que de lui
 * demander de recopier tout cela dans le modele, il dit une fois quelle colonne porte quoi.
 *
 * @param feuille     rang de la feuille dans le classeur, a partir de zero ; vide : la premiere
 * @param ligneEntete numero de la ligne d'en-tete tel que l'affiche le tableur (a partir de 1) ;
 *                    les donnees commencent juste en dessous
 * @param colonnes    champ -> rang de colonne a partir de zero (A = 0). Champs reconnus : ceux de
 *                    {@link #CHAMPS}. « designation » et « prix_ht » sont obligatoires ; sans
 *                    « code », les codes sont generes et les articles reconnus a leur designation.
 */
public record CorrespondanceImportDto(Integer feuille, Integer ligneEntete, Map<String, Integer> colonnes) {

    /** Les champs qu'une colonne peut alimenter, dans l'ordre ou l'ecran les presente. */
    public static final java.util.List<String> CHAMPS = java.util.List.of(
            "code", "designation", "prix_ht", "taux_tva", "seuil_alerte", "categorie",
            "unite", "stock_initial", "prix_achat_ht");
}
