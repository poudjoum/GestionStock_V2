package com.jumpy.tech.gestionstock.gestiondestock.importation;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Reconnaitre la ligne d'en-tete d'un classeur importe, ou qu'elle soit et quelle que soit sa mise
 * en forme.
 *
 * Le modele remis au commercant porte un bandeau de titre au-dessus des en-tetes, et des en-tetes
 * lisibles — « Prix HT * », « Seuil d'alerte ». Un fichier fait avant, ou par un autre logiciel,
 * porte ses en-tetes en premiere ligne et en minuscules — « prix_ht », « seuil_alerte ». Les deux
 * doivent passer : c'est la cle tiree du libelle qu'on compare, pas le libelle.
 */
public final class EnTeteDeClasseur {

    /** Assez pour sauter un bandeau, trop peu pour aller chercher un en-tete au milieu des donnees. */
    private static final int LIGNES_EXAMINEES = 10;

    /** Les petits mots qu'on ecrit ou non selon l'humeur : « seuil d'alerte » vaut « seuil alerte ». */
    private static final Set<String> MOTS_VIDES = Set.of("d", "de", "du", "des", "l", "la", "le", "les", "en");

    private EnTeteDeClasseur() {
    }

    /**
     * La cle d'un libelle d'en-tete : sans accent, sans casse, sans ce qui est entre parentheses,
     * sans l'asterisque des colonnes obligatoires, les mots joints par « _ ».
     *
     * « Prix HT * », « prix_ht » et « PRIX HT (hors taxes) » donnent tous « prix_ht ».
     */
    public static String cle(String libelle) {
        if (libelle == null) {
            return "";
        }
        String simple = Normalizer.normalize(libelle, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\([^)]*\\)", " ");
        return Arrays.stream(simple.split("[^a-z0-9]+"))
                .filter(mot -> !mot.isEmpty() && !MOTS_VIDES.contains(mot))
                .collect(Collectors.joining("_"));
    }

    /**
     * La ligne d'en-tete : la premiere, parmi les dix du haut, dont la premiere cellule porte la cle
     * attendue. A defaut, la premiere ligne non vide — pour que le refus dise ce qu'on y a lu.
     *
     * @return {@code null} si la feuille n'a aucune ligne
     */
    public static Row trouver(Sheet feuille, Function<Cell, String> texte, String premiereCle) {
        if (feuille == null || feuille.getPhysicalNumberOfRows() == 0) {
            return null;
        }
        int premiere = feuille.getFirstRowNum();
        Row repli = null;
        for (int index = premiere; index <= Math.min(feuille.getLastRowNum(), premiere + LIGNES_EXAMINEES); index++) {
            Row ligne = feuille.getRow(index);
            if (ligne == null) {
                continue;
            }
            if (repli == null) {
                repli = ligne;
            }
            if (premiereCle.equals(cle(texte.apply(ligne.getCell(0))))) {
                return ligne;
            }
        }
        return repli;
    }
}
