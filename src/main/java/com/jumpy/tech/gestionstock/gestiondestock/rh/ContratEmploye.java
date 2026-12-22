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

/** Un contrat, sans son salaire. Le plus recent deja commence est celui qui vaut. */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "contrat_employe")
public class ContratEmploye extends AbstractEntity {

    @Column(name = "id_employe", nullable = false)
    private Long idEmploye;
    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 12)
    private TypeContrat type;
    @Column(name = "debut", nullable = false)
    private LocalDate debut;
    @Column(name = "fin")
    private LocalDate fin;
    @Column(name = "fin_essai")
    private LocalDate finEssai;
    @Column(name = "poste", nullable = false, length = 100)
    private String poste;
    @Column(name = "categorie", length = 10)
    private String categorie;
    @Column(name = "echelon", length = 5)
    private String echelon;
    @Column(name = "heures_hebdo", nullable = false, precision = 4, scale = 1)
    private BigDecimal heuresHebdo;
}
