package com.jumpy.tech.gestionstock.gestiondestock.tresorerie;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import com.jumpy.tech.gestionstock.gestiondestock.entities.AbstractEntity;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement;

import java.time.LocalDate;

/** Le compte ou tombe l'argent d'un moyen de paiement, a partir d'un jour. */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "affectation_moyen")
public class AffectationMoyen extends AbstractEntity {

    @Column(name = "id_entreprise", nullable = false)
    private Long idEntreprise;
    @Enumerated(EnumType.STRING)
    @Column(name = "moyen", nullable = false, length = 20)
    private ModeReglement moyen;
    /** Nul : ce moyen n'est plus suivi a partir de ce jour. */
    @Column(name = "id_compte")
    private Long idCompte;
    @Column(name = "depuis", nullable = false)
    private LocalDate depuis;
}
