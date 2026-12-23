package com.jumpy.tech.gestionstock.gestiondestock.tresorerie;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Ce que la loi fait garder sur un paiement, pour le verser aux impots a la place du fournisseur. */
public enum RetenueSource {
    AUCUNE("Aucune", BigDecimal.ZERO),
    /** 10 % du loyer brut : articles 87 et 88 du Code general des impots 2026. */
    LOYER("Retenue sur loyer", new BigDecimal("10")),
    /** 5 %, plus 10 % de centimes communaux : article 92 bis et circulaire 008 du 2 mars 2012. */
    HONORAIRES("Retenue sur honoraires", new BigDecimal("5.5"));

    private final String libelle;
    private final BigDecimal taux;

    RetenueSource(String libelle, BigDecimal taux) {
        this.libelle = libelle;
        this.taux = taux;
    }

    public String libelle() {
        return libelle;
    }

    public BigDecimal sur(BigDecimal horsTaxe) {
        return horsTaxe.multiply(taux).divide(new BigDecimal("100"), 0, RoundingMode.HALF_UP);
    }
}
