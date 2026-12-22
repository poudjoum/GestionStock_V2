package com.jumpy.tech.gestionstock.gestiondestock.paie;

import com.jumpy.tech.gestionstock.gestiondestock.entities.AbstractEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Ce que gagne un employe a partir du premier d'un mois, jusqu'a la remuneration suivante. */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "remuneration")
public class Remuneration extends AbstractEntity {

    @Column(name = "id_employe", nullable = false)
    private Long idEmploye;
    @Column(name = "effet_le", nullable = false)
    private LocalDate effetLe;
    @Column(name = "salaire_base", nullable = false, precision = 19, scale = 0)
    private BigDecimal salaireBase;
    @Column(name = "transport", nullable = false, precision = 19, scale = 0)
    private BigDecimal transport;
    @Column(name = "logement", nullable = false)
    private boolean logement;
    @Column(name = "electricite", nullable = false)
    private boolean electricite;
    @Column(name = "eau", nullable = false)
    private boolean eau;
    @Column(name = "nourriture", nullable = false)
    private boolean nourriture;
    @Column(name = "domestiques", nullable = false)
    private int domestiques;
    @Column(name = "vehicules", nullable = false)
    private int vehicules;
    @Column(name = "telephone", nullable = false)
    private boolean telephone;
    @Column(name = "carburant", nullable = false)
    private boolean carburant;
    @Column(name = "gardiennage", nullable = false)
    private boolean gardiennage;
    @Column(name = "internet", nullable = false)
    private boolean internet;

    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "remuneration_prime", joinColumns = @JoinColumn(name = "id_remuneration"))
    private List<PrimePaie> primes = new ArrayList<>();
}
