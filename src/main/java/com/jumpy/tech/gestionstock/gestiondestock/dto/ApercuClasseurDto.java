package com.jumpy.tech.gestionstock.gestiondestock.dto;

import java.util.List;
import java.util.Map;

/**
 * Ce qu'on lit d'un classeur avant de l'importer : ses feuilles, ses colonnes, quelques valeurs
 * de chacune, et la correspondance que l'on devine. Rien n'est ecrit.
 *
 * @param feuilles     les noms des feuilles, dans l'ordre du classeur
 * @param feuille      le rang de la feuille lue, a partir de zero
 * @param ligneEntete  la ligne d'en-tete retenue, numerotee comme dans le tableur ; 0 si la feuille est vide
 * @param lignes       les lignes non vides sous l'en-tete
 * @param colonnes     les colonnes de la feuille qui portent un en-tete ou des valeurs
 * @param proposition  champ -> rang de colonne, devine d'apres les en-tetes ; a confirmer
 * @param conforme     vrai si le classeur suit deja le modele : il s'importe sans correspondance
 * @param derniereLigne la derniere ligne de la feuille, numerotee comme dans le tableur : jusqu'ou
 *                     l'ecran peut proposer de chercher l'en-tete quand il n'a pas ete trouve
 */
public record ApercuClasseurDto(
        List<String> feuilles,
        int feuille,
        int ligneEntete,
        int lignes,
        List<ColonneLueDto> colonnes,
        Map<String, Integer> proposition,
        boolean conforme,
        int derniereLigne) {

    /**
     * Une colonne telle que le commercant la voit dans son tableur.
     *
     * @param index    rang a partir de zero
     * @param lettre   « A », « B », … « AA »
     * @param libelle  l'en-tete, ou « Colonne X » quand la cellule est vide
     * @param exemples les premieres valeurs non vides, trois au plus
     */
    public record ColonneLueDto(int index, String lettre, String libelle, List<String> exemples) {
    }
}
