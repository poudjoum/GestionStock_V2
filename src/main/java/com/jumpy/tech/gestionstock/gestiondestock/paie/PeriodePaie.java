package com.jumpy.tech.gestionstock.gestiondestock.paie;

import com.jumpy.tech.gestionstock.gestiondestock.entities.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;

/** La paie d'un mois. */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "periode_paie")
public class PeriodePaie extends AbstractEntity {

    @Column(name = "id_entreprise", nullable = false)
    private Long idEntreprise;
    /** Le premier du mois. */
    @Column(name = "mois", nullable = false)
    private LocalDate mois;
    @Enumerated(EnumType.STRING)
    @Column(name = "statut", nullable = false, length = 10)
    private StatutPeriode statut;
    @Column(name = "validee_le")
    private Instant valideeLe;
    @Column(name = "validee_par", length = 100)
    private String valideePar;

    public LocalDate finDuMois() {
        return mois.withDayOfMonth(mois.lengthOfMonth());
    }
}
