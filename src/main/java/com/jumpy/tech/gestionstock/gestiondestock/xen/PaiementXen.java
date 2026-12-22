package com.jumpy.tech.gestionstock.gestiondestock.xen;

import com.jumpy.tech.gestionstock.gestiondestock.entities.AbstractEntity;
import com.jumpy.tech.gestionstock.gestiondestock.entities.FormuleAbonnement;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

/** Une demande de paiement faite a Xen, et ce qu'elle est devenue (voir la migration V47). */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "paiement_xen")
public class PaiementXen extends AbstractEntity {

    @Column(name = "id_entreprise", nullable = false)
    private Long idEntreprise;

    @Enumerated(EnumType.STRING)
    @Column(name = "usage", nullable = false, length = 12)
    private UsageXen usage;

    @Column(name = "id_facture")
    private Long idFacture;

    @Enumerated(EnumType.STRING)
    @Column(name = "formule", length = 10)
    private FormuleAbonnement formule;

    /** Ce que le client paie, en francs entiers. */
    @Column(name = "montant", nullable = false, precision = 19, scale = 0)
    private BigDecimal montant;

    /** Ce que la facture en retient, avec ses centimes. */
    @Column(name = "montant_regle", nullable = false, precision = 19, scale = 2)
    private BigDecimal montantRegle;

    @Column(name = "cle", nullable = false, length = 64)
    private String cle;

    @Column(name = "reference", length = 20)
    private String reference;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut", nullable = false, length = 12)
    private StatutPaiementXen statut;

    @Column(name = "expire_le")
    private Instant expireLe;

    @Column(name = "numero_client", length = 20)
    private String numeroClient;

    @Column(name = "motif", length = 300)
    private String motif;

    @Column(name = "id_caissier")
    private Long idCaissier;

    @Column(name = "id_session_caisse")
    private Long idSessionCaisse;

    @Column(name = "demande_par", length = 100)
    private String demandePar;

    @Column(name = "id_reglement")
    private Long idReglement;

    @Column(name = "id_paiement_abonnement")
    private Long idPaiementAbonnement;

    @Column(name = "reference_remboursement", length = 40)
    private String referenceRemboursement;
}
