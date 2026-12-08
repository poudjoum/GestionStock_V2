package com.jumpy.tech.gestionstock.gestiondestock.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * De l'argent qui quitte le tiroir : une depense justifiee ou un versement.
 *
 * Sans eux, le tiroir du soir ne se comprend pas : deux cent mille francs portes a la banque a
 * midi ressembleraient a un manque de deux cent mille francs.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "mouvement_caisse")
public class MouvementCaisse extends AbstractEntity {

    @ManyToOne
    @JoinColumn(name = "id_session_caisse", nullable = false)
    private SessionCaisse session;

    @Column(name = "id_entreprise", nullable = false)
    private Long idEntreprise;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 10)
    private TypeMouvementCaisse type;

    /** Especes ou cheque : seuls ces deux-la sont dans le tiroir. */
    @Enumerated(EnumType.STRING)
    @Column(name = "mode", nullable = false, length = 20)
    private ModeReglement mode;

    @Column(name = "montant", nullable = false)
    private BigDecimal montant;

    @Column(name = "date_mouvement", nullable = false)
    private Instant dateMouvement;

    @Column(name = "motif", nullable = false, length = 500)
    private String motif;

    @Column(name = "categorie", length = 50)
    private String categorie;

    @Enumerated(EnumType.STRING)
    @Column(name = "destination", length = 10)
    private DestinationVersement destination;

    @Column(name = "beneficiaire")
    private String beneficiaire;

    /** Le numero de la piece justificative, du bordereau, du cheque. */
    @Column(name = "reference", length = 100)
    private String reference;

    @Column(name = "id_auteur")
    private Long idAuteur;

    /** Combien de cheques sortent ; nul pour des especes. */
    @Column(name = "nombre_cheques")
    private Integer nombreCheques;
}
