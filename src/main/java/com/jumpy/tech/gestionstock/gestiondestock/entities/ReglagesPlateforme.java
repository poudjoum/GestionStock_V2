package com.jumpy.tech.gestionstock.gestiondestock.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * Les reglages de la plateforme, tenus par l'editeur : une seule ligne, d'identifiant 1.
 *
 * Les tarifs vivent ici plutot que dans la configuration : les changer ne doit pas demander un
 * redeploiement, et le commercant doit lire ceux du jour.
 */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "reglages_plateforme")
public class ReglagesPlateforme extends AbstractEntity {

    /** L'identifiant de l'unique ligne. */
    public static final long UNIQUE = 1L;

    @Column(name = "prix_mensuel", precision = 19, scale = 2)
    private BigDecimal prixMensuel;

    @Column(name = "prix_annuel", precision = 19, scale = 2)
    private BigDecimal prixAnnuel;

    /** Comment payer : numeros Mobile Money, coordonnees bancaires, a qui s'adresser. */
    @Column(name = "instructions_paiement", length = 2000)
    private String instructionsPaiement;

    /** Le numero Xen de l'editeur : vide, les abonnements ne se paient pas avec Xen. */
    @Column(name = "xen_numero_editeur", length = 20)
    private String xenNumeroEditeur;
}
