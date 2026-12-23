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

/** Un virement interne, un apport, un retrait, un versement a l'Etat, une correction. */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "operation_compte")
public class OperationCompte extends AbstractEntity {

    @Column(name = "id_entreprise", nullable = false)
    private Long idEntreprise;
    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 12)
    private TypeOperation type;
    @Column(name = "jour", nullable = false)
    private LocalDate jour;
    @Column(name = "id_compte", nullable = false)
    private Long idCompte;
    @Column(name = "id_compte_destination")
    private Long idCompteDestination;
    @Column(name = "montant", nullable = false, precision = 19, scale = 0)
    private BigDecimal montant;
    @Column(name = "motif", length = 200)
    private String motif;
    @Column(name = "reference", length = 100)
    private String reference;
    @Column(name = "note_par", length = 100)
    private String notePar;
    /** Le versement de ce qui a ete retenu a des fournisseurs, et le mois de leurs paiements. */
    @Enumerated(EnumType.STRING)
    @Column(name = "retenue", length = 10)
    private RetenueSource retenue;
    @Column(name = "mois_retenue")
    private LocalDate moisRetenue;
}
