package com.jumpy.tech.gestionstock.gestiondestock.paie;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** Une ligne imprimee du bulletin. */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Embeddable
public class LigneBulletin {

    @Column(name = "code", nullable = false, length = 20)
    private String code;
    @Column(name = "libelle", nullable = false, length = 120)
    private String libelle;
    @Column(name = "base", precision = 19, scale = 2)
    private BigDecimal base;
    @Column(name = "taux", precision = 9, scale = 4)
    private BigDecimal taux;
    @Column(name = "gain", precision = 19, scale = 0)
    private BigDecimal gain;
    @Column(name = "retenue", precision = 19, scale = 0)
    private BigDecimal retenue;
    @Column(name = "taux_patronal", precision = 9, scale = 4)
    private BigDecimal tauxPatronal;
    @Column(name = "charge_patronale", precision = 19, scale = 0)
    private BigDecimal chargePatronale;
}
