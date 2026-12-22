package com.jumpy.tech.gestionstock.gestiondestock.rh;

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

/** Une absence accordee ou constatee. Annulee, elle reste lisible mais ne compte plus. */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "conge_employe")
public class CongeEmploye extends AbstractEntity {

    @Column(name = "id_employe", nullable = false)
    private Long idEmploye;
    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 16)
    private TypeConge type;
    @Column(name = "debut", nullable = false)
    private LocalDate debut;
    @Column(name = "fin", nullable = false)
    private LocalDate fin;
    @Column(name = "jours", nullable = false, precision = 5, scale = 1)
    private BigDecimal jours;
    @Column(name = "paye", nullable = false)
    private boolean paye;
    @Column(name = "motif", length = 300)
    private String motif;
    @Column(name = "annule", nullable = false)
    private boolean annule;

    /** Ce que ce conge prend sur une periode : tout s'il y tient, sinon les jours ouvrables qu'il y couvre. */
    public BigDecimal joursEntre(LocalDate de, LocalDate a) {
        if (fin.isBefore(de) || debut.isAfter(a)) {
            return BigDecimal.ZERO;
        }
        if (!debut.isBefore(de) && !fin.isAfter(a)) {
            return jours;
        }
        LocalDate du = debut.isBefore(de) ? de : debut;
        LocalDate au = fin.isAfter(a) ? a : fin;
        return BigDecimal.valueOf(JoursOuvrables.entre(du, au));
    }
}
