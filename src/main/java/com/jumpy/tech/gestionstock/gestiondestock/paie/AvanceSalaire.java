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

import java.math.BigDecimal;
import java.time.LocalDate;

/** De l'argent avance a un employe. Ce qu'il reste a rendre se deduit des bulletins, jamais ne se saisit. */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "avance_salaire")
public class AvanceSalaire extends AbstractEntity {

    @Column(name = "id_employe", nullable = false)
    private Long idEmploye;
    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 8)
    private TypeAvance type;
    @Column(name = "versee_le", nullable = false)
    private LocalDate verseeLe;
    @Column(name = "montant", nullable = false, precision = 19, scale = 0)
    private BigDecimal montant;
    @Column(name = "mensualite", nullable = false, precision = 19, scale = 0)
    private BigDecimal mensualite;
    @Enumerated(EnumType.STRING)
    @Column(name = "moyen", nullable = false, length = 20)
    private MoyenVersement moyen;
    @Column(name = "motif", length = 300)
    private String motif;
    @Column(name = "annulee", nullable = false)
    private boolean annulee;
}
