package com.jumpy.tech.gestionstock.gestiondestock.paie;

import com.jumpy.tech.gestionstock.gestiondestock.entities.AbstractEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Un bulletin de paie. Il recopie ce qu'il imprime — nom, poste, numeros — pour rester ce qu'il etait
 * quand le dossier change.
 */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "bulletin_paie")
public class BulletinPaie extends AbstractEntity {

    @Column(name = "id_periode", nullable = false)
    private Long idPeriode;
    @Column(name = "id_employe", nullable = false)
    private Long idEmploye;
    @Column(name = "matricule", nullable = false, length = 20)
    private String matricule;
    @Column(name = "nom", nullable = false, length = 201)
    private String nom;
    @Column(name = "poste", length = 100)
    private String poste;
    @Column(name = "categorie", length = 20)
    private String categorie;
    @Column(name = "numero_cnps", length = 30)
    private String numeroCnps;
    @Column(name = "niu", length = 30)
    private String niu;
    @Column(name = "numero_employeur", length = 30)
    private String numeroEmployeur;
    @Column(name = "embauche", nullable = false)
    private LocalDate embauche;
    @Column(name = "heures_hebdo", nullable = false, precision = 4, scale = 1)
    private BigDecimal heuresHebdo;
    @Column(name = "jours_ouvrables", nullable = false, precision = 5, scale = 1)
    private BigDecimal joursOuvrables;
    @Column(name = "jours_payes", nullable = false, precision = 5, scale = 1)
    private BigDecimal joursPayes;
    @Column(name = "solde_conges", precision = 6, scale = 2)
    private BigDecimal soldeConges;
    @Column(name = "hs_jour1", nullable = false, precision = 5, scale = 1)
    private BigDecimal hsJour1 = BigDecimal.ZERO;
    @Column(name = "hs_jour2", nullable = false, precision = 5, scale = 1)
    private BigDecimal hsJour2 = BigDecimal.ZERO;
    @Column(name = "hs_jour3", nullable = false, precision = 5, scale = 1)
    private BigDecimal hsJour3 = BigDecimal.ZERO;
    @Column(name = "hs_dimanche", nullable = false, precision = 5, scale = 1)
    private BigDecimal hsDimanche = BigDecimal.ZERO;
    @Column(name = "hs_nuit", nullable = false, precision = 5, scale = 1)
    private BigDecimal hsNuit = BigDecimal.ZERO;
    @Column(name = "salaire_base", nullable = false, precision = 19, scale = 0)
    private BigDecimal salaireBase;
    @Column(name = "brut", nullable = false, precision = 19, scale = 0)
    private BigDecimal brut;
    @Column(name = "brut_taxable", nullable = false, precision = 19, scale = 0)
    private BigDecimal brutTaxable;
    @Column(name = "base_cnps", nullable = false, precision = 19, scale = 0)
    private BigDecimal baseCnps;
    @Column(name = "retenues", nullable = false, precision = 19, scale = 0)
    private BigDecimal retenues;
    @Column(name = "charges_patronales", nullable = false, precision = 19, scale = 0)
    private BigDecimal chargesPatronales;
    @Column(name = "avances", nullable = false, precision = 19, scale = 0)
    private BigDecimal avances;
    @Column(name = "net_a_payer", nullable = false, precision = 19, scale = 0)
    private BigDecimal netAPayer;
    @Column(name = "verse_le")
    private LocalDate verseLe;
    @Enumerated(EnumType.STRING)
    @Column(name = "verse_moyen", length = 20)
    private MoyenVersement verseMoyen;
    @Column(name = "verse_reference", length = 100)
    private String verseReference;
    @Column(name = "verse_par", length = 100)
    private String versePar;

    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    @ElementCollection
    @CollectionTable(name = "bulletin_ligne", joinColumns = @JoinColumn(name = "id_bulletin"))
    @OrderColumn(name = "ordre")
    private List<LigneBulletin> lignes = new ArrayList<>();

    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    @ElementCollection
    @CollectionTable(name = "bulletin_prime", joinColumns = @JoinColumn(name = "id_bulletin"))
    private List<PrimePaie> primesDuMois = new ArrayList<>();

    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    @ElementCollection
    @CollectionTable(name = "avance_reprise", joinColumns = @JoinColumn(name = "id_bulletin"))
    private List<RepriseAvance> reprises = new ArrayList<>();
}
