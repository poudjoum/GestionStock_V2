package com.jumpy.tech.gestionstock.gestiondestock.fiscal;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/** Ce qu'un mois a produit et coute, tel que l'outil l'a enregistre. */
class ChiffresDuMois {

    static final String[] CNPS = {"PENSION", "FAMILLE", "RISQUE"};
    static final String[] IMPOTS_SALAIRES = {"IRPP", "CAC", "CFC", "FNE", "RAV", "TDL"};

    BigDecimal ventes = BigDecimal.ZERO;
    BigDecimal cout = BigDecimal.ZERO;
    BigDecimal ventesSansCout = BigDecimal.ZERO;
    BigDecimal pertes = BigDecimal.ZERO;
    BigDecimal tvaCollectee = BigDecimal.ZERO;
    BigDecimal tvaDeductible = BigDecimal.ZERO;
    /** Ce que la base arrondie au millier retire de la TVA a declarer ; zero avant 2027. */
    BigDecimal arrondiTva = BigDecimal.ZERO;
    /** Recu des clients en especes, pour l'Etat : ni vente ni charge. */
    BigDecimal timbre = BigDecimal.ZERO;
    long ventesSansFacture;
    BigDecimal montantSansFacture = BigDecimal.ZERO;
    BigDecimal salaires = BigDecimal.ZERO;
    BigDecimal chargesPatronales = BigDecimal.ZERO;
    boolean paieEnBrouillon;
    boolean paieValidee;
    final Map<String, BigDecimal> cotisations = new HashMap<>();
    /** Hors la TVA recuperee : c'est ce que la depense a vraiment coute. */
    final Map<CategorieDepense, BigDecimal> depenses = new EnumMap<>(CategorieDepense.class);
    final Map<String, BigDecimal> sortiesDeCaisse = new TreeMap<>();

    BigDecimal cotisations(String... codes) {
        BigDecimal somme = BigDecimal.ZERO;
        for (String code : codes) {
            somme = somme.add(cotisations.getOrDefault(code, BigDecimal.ZERO));
        }
        return somme;
    }
}
