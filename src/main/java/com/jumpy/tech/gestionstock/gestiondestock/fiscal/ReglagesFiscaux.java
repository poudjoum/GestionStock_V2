package com.jumpy.tech.gestionstock.gestiondestock.fiscal;

import com.jumpy.tech.gestionstock.gestiondestock.entities.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Ce que l'impot demande de savoir du commerce. Voir la migration V49. */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "reglages_fiscaux")
public class ReglagesFiscaux extends AbstractEntity {

    @Column(name = "id_entreprise", nullable = false)
    private Long idEntreprise;
    @Enumerated(EnumType.STRING)
    @Column(name = "regime", nullable = false, length = 4)
    private RegimeFiscal regime;
    @Enumerated(EnumType.STRING)
    @Column(name = "activite", nullable = false, length = 10)
    private ActiviteFiscale activite;
    @Enumerated(EnumType.STRING)
    @Column(name = "centre", nullable = false, length = 10)
    private CentreImpots centre;
    @Column(name = "societe", nullable = false)
    private boolean societe;
    @Column(name = "adherent_cga", nullable = false)
    private boolean adherentCga;
    @Column(name = "igs_trimestriel", nullable = false)
    private boolean igsTrimestriel;
    @Column(name = "salaires_mensuels", nullable = false)
    private boolean salairesMensuels;
    @Column(name = "depuis", nullable = false)
    private LocalDate depuis;
    @Column(name = "credit_tva", nullable = false, precision = 19, scale = 0)
    private BigDecimal creditTva;
    @Column(name = "ventes_avant", nullable = false, precision = 19, scale = 0)
    private BigDecimal ventesAvant;
    @Column(name = "ventes_annee_precedente", precision = 19, scale = 0)
    private BigDecimal ventesAnneePrecedente;
}
