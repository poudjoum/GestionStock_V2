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
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.CategorieDepense;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Ce que le commerce doit a un fournisseur. Ce qui en est paye se somme a la lecture. */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "facture_fournisseur")
public class FactureFournisseur extends AbstractEntity {

    @Column(name = "id_entreprise", nullable = false)
    private Long idEntreprise;
    @Column(name = "id_fournisseur", nullable = false)
    private Long idFournisseur;
    @Column(name = "id_commande")
    private Long idCommande;
    /** La part de la commande que cette facture couvre, au prix commande. */
    @Column(name = "valeur_couverte", nullable = false, precision = 19, scale = 0)
    private BigDecimal valeurCouverte = BigDecimal.ZERO;
    @Column(name = "numero", length = 60)
    private String numero;
    @Column(name = "jour", nullable = false)
    private LocalDate jour;
    @Column(name = "echeance")
    private LocalDate echeance;
    @Enumerated(EnumType.STRING)
    @Column(name = "categorie", nullable = false, length = 20)
    private CategorieDepense categorie;
    @Column(name = "libelle", nullable = false, length = 200)
    private String libelle;
    @Column(name = "montant_ttc", nullable = false, precision = 19, scale = 0)
    private BigDecimal montantTtc;
    @Column(name = "montant_tva", nullable = false, precision = 19, scale = 0)
    private BigDecimal montantTva = BigDecimal.ZERO;
    /** Le precompte sur achats : une avance sur l'impot du commerce, pas un cout. */
    @Column(name = "precompte", nullable = false, precision = 19, scale = 0)
    private BigDecimal precompte = BigDecimal.ZERO;
    @Column(name = "niu_fournisseur", length = 30)
    private String niuFournisseur;
    @Column(name = "facture_electronique", nullable = false)
    private boolean factureElectronique;
    @Enumerated(EnumType.STRING)
    @Column(name = "retenue", nullable = false, length = 10)
    private RetenueSource retenue = RetenueSource.AUCUNE;
    @Column(name = "montant_retenue", nullable = false, precision = 19, scale = 0)
    private BigDecimal montantRetenue = BigDecimal.ZERO;
    /** Payee avant le suivi des comptes : aucun solde n'en porte la trace. */
    @Column(name = "deja_payee", nullable = false)
    private boolean dejaPayee;

    /** Ce que le fournisseur doit recevoir : la retenue, elle, va aux impots. */
    public BigDecimal netAPayer() {
        return montantTtc.subtract(montantRetenue);
    }
}
