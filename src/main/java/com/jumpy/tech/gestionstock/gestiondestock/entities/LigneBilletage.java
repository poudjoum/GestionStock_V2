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

/**
 * Combien de billets ou de pieces d'une coupure, a un moment du tiroir.
 *
 * Compter coupure par coupure plutot que saisir un total : c'est ce qui permet, devant un ecart,
 * de retrouver l'erreur — un billet de 2 000 compte pour un de 1 000 — au lieu de seulement la
 * constater.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "ligne_billetage")
public class LigneBilletage extends AbstractEntity {

    @ManyToOne
    @JoinColumn(name = "id_session_caisse", nullable = false)
    private SessionCaisse session;

    @Enumerated(EnumType.STRING)
    @Column(name = "moment", nullable = false, length = 10)
    private MomentBilletage moment;

    @Column(name = "coupure", nullable = false)
    private BigDecimal coupure;

    @Column(name = "quantite", nullable = false)
    private Integer quantite;

    public BigDecimal montant() {
        return coupure.multiply(BigDecimal.valueOf(quantite));
    }
}
