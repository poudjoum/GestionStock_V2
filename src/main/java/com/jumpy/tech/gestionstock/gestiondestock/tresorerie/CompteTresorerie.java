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

import java.math.BigDecimal;
import java.time.LocalDate;

/** Un endroit ou le commerce garde de l'argent. Son solde se calcule, il ne s'ecrit pas. */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "compte_tresorerie")
public class CompteTresorerie extends AbstractEntity {

    @Column(name = "id_entreprise", nullable = false)
    private Long idEntreprise;
    @Column(name = "nom", nullable = false, length = 80)
    private String nom;
    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 15)
    private TypeCompte type;
    /** Le numero du compte en banque, ou celui du telephone. */
    @Column(name = "numero", length = 60)
    private String numero;
    /** Ce qu'il contenait le matin de `depuis`. */
    @Column(name = "solde_depart", nullable = false, precision = 19, scale = 0)
    private BigDecimal soldeDepart;
    @Column(name = "depuis", nullable = false)
    private LocalDate depuis;
    @Column(name = "ferme", nullable = false)
    private boolean ferme;
}
