package com.jumpy.tech.gestionstock.gestiondestock.fiscal;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** Une etape du calcul, telle qu'elle s'affiche. */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Embeddable
public class LigneDeclaration {

    @Column(name = "libelle", nullable = false, length = 150)
    private String libelle;
    @Column(name = "montant", precision = 19, scale = 0)
    private BigDecimal montant;
}
