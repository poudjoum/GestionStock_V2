package com.jumpy.tech.gestionstock.gestiondestock.fiscal;

import com.jumpy.tech.gestionstock.gestiondestock.entities.AbstractEntity;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement;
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

/** Une depense du commerce, payee hors du tiroir-caisse. */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "depense")
public class Depense extends AbstractEntity {

    @Column(name = "id_entreprise", nullable = false)
    private Long idEntreprise;
    @Column(name = "jour", nullable = false)
    private LocalDate jour;
    @Enumerated(EnumType.STRING)
    @Column(name = "categorie", nullable = false, length = 20)
    private CategorieDepense categorie;
    @Column(name = "libelle", nullable = false, length = 200)
    private String libelle;
    @Column(name = "fournisseur", length = 150)
    private String fournisseur;
    @Column(name = "niu_fournisseur", length = 30)
    private String niuFournisseur;
    @Column(name = "montant_ttc", nullable = false, precision = 19, scale = 0)
    private BigDecimal montantTtc;
    @Column(name = "montant_tva", nullable = false, precision = 19, scale = 0)
    private BigDecimal montantTva;
    @Enumerated(EnumType.STRING)
    /** Nul pour une facture fournisseur dont rien n'est encore paye. */
    @Column(name = "moyen", length = 20)
    private ModeReglement moyen;
    @Column(name = "reference", length = 100)
    private String reference;
    @Column(name = "facture_electronique", nullable = false)
    private boolean factureElectronique;
    @Column(name = "tva_deductible", nullable = false, precision = 19, scale = 0)
    private BigDecimal tvaDeductible;
    @Column(name = "mois_tva", nullable = false)
    private LocalDate moisTva;
    /** Le compte d'ou l'argent est parti ; nul : celui qui recoit ce moyen de paiement. */
    @Column(name = "id_compte")
    private Long idCompte;
    /** La facture fournisseur dont cette depense est la trace au bilan. */
    @Column(name = "id_facture_fournisseur")
    private Long idFactureFournisseur;
    /** Pour une facture fournisseur : le jour ou sa TVA devient recuperable. Nul : pas encore. */
    @Column(name = "jour_tva")
    private LocalDate jourTva;
}
