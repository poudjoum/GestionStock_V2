package com.jumpy.tech.gestionstock.gestiondestock.paie;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** Une prime, mensuelle ou d'un seul mois. */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Embeddable
public class PrimePaie {

    @Column(name = "libelle", nullable = false, length = 80)
    private String libelle;
    @Column(name = "montant", nullable = false, precision = 19, scale = 0)
    private BigDecimal montant;
    /** Fausse pour un remboursement de frais : ni impose, ni cotise. */
    @Column(name = "imposable", nullable = false)
    private boolean imposable;
    /** Attachee a la nature du travail : elle entre dans le taux des heures supplementaires. */
    @Column(name = "liee_au_travail", nullable = false)
    private boolean lieeAuTravail;

    CalculPaie.Prime pourLeCalcul() {
        return new CalculPaie.Prime(libelle, montant, imposable, lieeAuTravail);
    }
}
