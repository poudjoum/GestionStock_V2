package com.jumpy.tech.gestionstock.gestiondestock.fiscal;

import com.jumpy.tech.gestionstock.gestiondestock.entities.AbstractEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import lombok.ToString;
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
import java.util.ArrayList;
import java.util.List;

/** Une declaration notee faite, avec les montants declares ce jour-la. */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "declaration_fiscale")
public class DeclarationFiscale extends AbstractEntity {

    @Column(name = "id_entreprise", nullable = false)
    private Long idEntreprise;
    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20)
    private TypeDeclaration type;
    @Column(name = "debut", nullable = false)
    private LocalDate debut;
    @Column(name = "fin", nullable = false)
    private LocalDate fin;
    @Column(name = "montant", precision = 19, scale = 0)
    private BigDecimal montant;
    @Column(name = "credit_reporte", nullable = false, precision = 19, scale = 0)
    private BigDecimal creditReporte = BigDecimal.ZERO;
    @Column(name = "faite_le", nullable = false)
    private LocalDate faiteLe;
    @Column(name = "reference", length = 100)
    private String reference;
    @Column(name = "faite_par", length = 100)
    private String faitePar;

    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    @ElementCollection
    @CollectionTable(name = "declaration_ligne", joinColumns = @JoinColumn(name = "id_declaration"))
    @OrderColumn(name = "ordre")
    private List<LigneDeclaration> lignes = new ArrayList<>();
}
