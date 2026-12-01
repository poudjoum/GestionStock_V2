package com.jumpy.tech.gestionstock.gestiondestock.entities;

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

/**
 * Un paiement d'abonnement recu par l'editeur, et ce qu'il a fait de l'echeance.
 *
 * L'echeance d'avant et celle d'apres sont figees ici : quand une date est contestee, c'est cet
 * historique qu'on relit ensemble, et il ne doit pas dependre de ce qu'on a fait depuis.
 */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "paiement_abonnement")
public class PaiementAbonnement extends AbstractEntity {

    @Column(name = "id_entreprise", nullable = false)
    private Long idEntreprise;

    @Enumerated(EnumType.STRING)
    @Column(name = "formule", nullable = false, length = 10)
    private FormuleAbonnement formule;

    @Column(name = "montant", nullable = false, precision = 19, scale = 2)
    private BigDecimal montant;

    @Enumerated(EnumType.STRING)
    @Column(name = "moyen", nullable = false, length = 20)
    private MoyenPaiement moyen;

    /** Le numero de transaction Mobile Money, la reference du virement : ce qui prouve le paiement. */
    @Column(name = "reference", length = 100)
    private String reference;

    @Column(name = "paye_le", nullable = false)
    private LocalDate payeLe;

    @Column(name = "echeance_avant")
    private LocalDate echeanceAvant;

    @Column(name = "echeance_apres", nullable = false)
    private LocalDate echeanceApres;

    /** L'identifiant de l'editeur qui l'a enregistre. */
    @Column(name = "enregistre_par", length = 100)
    private String enregistrePar;
}
