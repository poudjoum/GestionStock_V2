package com.jumpy.tech.gestionstock.gestiondestock.paie;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** Ce qu'un bulletin a repris d'une avance. */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Embeddable
public class RepriseAvance {

    @Column(name = "id_avance", nullable = false)
    private Long idAvance;
    @Column(name = "montant", nullable = false, precision = 19, scale = 0)
    private BigDecimal montant;
}
