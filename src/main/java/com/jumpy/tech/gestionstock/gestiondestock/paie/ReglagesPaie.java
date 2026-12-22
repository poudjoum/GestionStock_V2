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

/** Ce qui depend du commerce dans sa paie : son immatriculation CNPS et ses usages. */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "reglages_paie")
public class ReglagesPaie extends AbstractEntity {

    /** Un jour ouvrable et demi par mois de service (Code du travail, article 89). */
    public static final BigDecimal CONGE_LEGAL = new BigDecimal("1.5");

    @Column(name = "id_entreprise", nullable = false)
    private Long idEntreprise;
    @Column(name = "numero_employeur", length = 30)
    private String numeroEmployeur;
    @Enumerated(EnumType.STRING)
    @Column(name = "regime_cnps", nullable = false, length = 12)
    private RegimeCnps regimeCnps = RegimeCnps.GENERAL;
    @Enumerated(EnumType.STRING)
    @Column(name = "groupe_risque", nullable = false, length = 1)
    private GroupeRisque groupeRisque = GroupeRisque.A;
    @Column(name = "jours_conge_par_mois", nullable = false, precision = 4, scale = 2)
    private BigDecimal joursCongeParMois = CONGE_LEGAL;
    @Column(name = "prime_anciennete", nullable = false)
    private boolean primeAnciennete = true;
}
