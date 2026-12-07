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
 * Le tiroir d'un caissier, de son ouverture a la validation du gerant.
 *
 * Avant elle, la caisse se lisait par magasin et par jour : on savait ce qui etait entre, pas
 * dans quel tiroir. C'est la session qui rend un ecart attribuable a quelqu'un.
 *
 * L'ecart officiel est celui du gerant : l'argent qu'il a recu, moins ce que le systeme
 * attendait. Ce que le caissier declare a la cloture est garde a cote, pour savoir si un manque
 * est apparu dans le tiroir ou entre le tiroir et le gerant.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "session_caisse")
public class SessionCaisse extends AbstractEntity {

    @Column(name = "id_entreprise", nullable = false)
    private Long idEntreprise;

    @ManyToOne
    @JoinColumn(name = "id_site", nullable = false)
    private Site site;

    @Column(name = "id_caissier", nullable = false)
    private Long idCaissier;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut", nullable = false, length = 10)
    private StatutSessionCaisse statut;

    @Column(name = "ouverte_le", nullable = false)
    private Instant ouverteLe;

    /** Le total du billetage d'ouverture. */
    @Column(name = "fond_ouverture", nullable = false)
    private BigDecimal fondOuverture;

    // --- La cloture du caissier

    @Column(name = "cloturee_le")
    private Instant clotureeLe;

    @Column(name = "especes_declarees")
    private BigDecimal especesDeclarees;

    @Column(name = "cheques_declares_nombre")
    private Integer chequesDeclaresNombre;

    @Column(name = "cheques_declares_montant")
    private BigDecimal chequesDeclaresMontant;

    @Column(name = "commentaire_cloture", length = 1000)
    private String commentaireCloture;

    // --- Ce que le systeme attendait, fige a la validation

    @Column(name = "especes_attendues")
    private BigDecimal especesAttendues;

    @Column(name = "cheques_attendus_nombre")
    private Integer chequesAttendusNombre;

    @Column(name = "cheques_attendus_montant")
    private BigDecimal chequesAttendusMontant;

    // --- La validation du gerant

    @Column(name = "validee_le")
    private Instant valideeLe;

    @Column(name = "id_validateur")
    private Long idValidateur;

    @Column(name = "especes_recues")
    private BigDecimal especesRecues;

    @Column(name = "cheques_recus_nombre")
    private Integer chequesRecusNombre;

    @Column(name = "cheques_recus_montant")
    private BigDecimal chequesRecusMontant;

    /** Especes recues moins especes attendues : negatif quand il manque de l'argent. */
    @Column(name = "ecart_especes")
    private BigDecimal ecartEspeces;

    @Column(name = "ecart_cheques")
    private BigDecimal ecartCheques;

    @Column(name = "observation_validation", length = 1000)
    private String observationValidation;
}
