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
import com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Un paiement a un fournisseur, et le compte d'ou il est parti. */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "reglement_fournisseur")
public class ReglementFournisseur extends AbstractEntity {

    @Column(name = "id_entreprise", nullable = false)
    private Long idEntreprise;
    @Column(name = "id_facture", nullable = false)
    private Long idFacture;
    @Column(name = "id_compte", nullable = false)
    private Long idCompte;
    @Column(name = "jour", nullable = false)
    private LocalDate jour;
    @Column(name = "montant", nullable = false, precision = 19, scale = 0)
    private BigDecimal montant;
    @Enumerated(EnumType.STRING)
    @Column(name = "moyen", nullable = false, length = 20)
    private ModeReglement moyen;
    @Column(name = "reference", length = 100)
    private String reference;
    /** La sortie du tiroir, quand l'argent y a ete pris : le meme argent, compte une fois. */
    @Column(name = "id_mouvement_caisse")
    private Long idMouvementCaisse;
    @Column(name = "note_par", length = 100)
    private String notePar;
}
