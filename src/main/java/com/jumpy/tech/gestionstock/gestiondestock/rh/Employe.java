package com.jumpy.tech.gestionstock.gestiondestock.rh;

import com.jumpy.tech.gestionstock.gestiondestock.entities.AbstractEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.List;

/**
 * Le dossier d'une personne employee par le commerce.
 *
 * Distinct du compte qui ouvre l'application : le gardien est employe et ne se connecte jamais.
 * Aucun montant ici — le gerant lit ce dossier, pas les salaires (voir la migration V48).
 */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "employe")
public class Employe extends AbstractEntity {

    @Column(name = "id_entreprise", nullable = false)
    private Long idEntreprise;
    @Column(name = "id_site")
    private Long idSite;
    /** Le compte qu'il ouvre dans l'application, s'il en a un. */
    @Column(name = "id_utilisateur")
    private Long idUtilisateur;
    @Column(name = "matricule", nullable = false, length = 20)
    private String matricule;
    @Column(name = "nom", nullable = false, length = 100)
    private String nom;
    @Column(name = "prenoms", length = 100)
    private String prenoms;
    @Enumerated(EnumType.STRING)
    @Column(name = "sexe", nullable = false, length = 1)
    private Sexe sexe;
    @Column(name = "date_naissance")
    private LocalDate dateNaissance;
    @Column(name = "lieu_naissance", length = 100)
    private String lieuNaissance;
    @Column(name = "numero_cni", length = 30)
    private String numeroCni;
    @Column(name = "numero_cnps", length = 30)
    private String numeroCnps;
    @Column(name = "niu", length = 30)
    private String niu;
    @Column(name = "telephone", length = 30)
    private String telephone;
    @Column(name = "email", length = 150)
    private String email;
    @Column(name = "adresse")
    private String adresse;
    @Column(name = "situation", length = 12)
    private String situation;
    @Column(name = "contact_urgence", length = 200)
    private String contactUrgence;
    @Column(name = "embauche", nullable = false)
    private LocalDate embauche;
    @Column(name = "sortie")
    private LocalDate sortie;
    @Enumerated(EnumType.STRING)
    @Column(name = "motif_sortie", length = 20)
    private MotifSortie motifSortie;
    @Column(name = "conges_reprise", precision = 6, scale = 2)
    private BigDecimal congesReprise;
    @Column(name = "conges_reprise_le")
    private LocalDate congesRepriseLe;
    @Column(name = "carte_invalidite_au")
    private LocalDate carteInvaliditeAu;
    @Column(name = "premier_emploi_le")
    private LocalDate premierEmploiLe;

    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    @ElementCollection
    @CollectionTable(name = "employe_enfant", joinColumns = @JoinColumn(name = "id_employe"))
    @Column(name = "naissance", nullable = false)
    private List<LocalDate> enfants = new ArrayList<>();

    public String nomComplet() {
        return prenoms == null || prenoms.isBlank() ? nom : nom + " " + prenoms;
    }

    /** CGI, article 124 quater : la carte expiree, la dispense cesse. */
    public boolean dispenseHandicap(LocalDate jour) {
        return carteInvaliditeAu != null && !carteInvaliditeAu.isBefore(jour);
    }

    /** CGI, article 105 : trois ans a compter de la signature du contrat, cinq pour une femme des 2027. */
    public boolean dispensePremierEmploi(LocalDate jour) {
        return premierEmploiLe != null && !premierEmploiLe.isAfter(jour)
                && jour.isBefore(premierEmploiLe.plusYears(femmeDes2027(sexe, premierEmploiLe) ? 5 : 3));
    }

    /** CGI, article 105 : avoir moins de cet age le jour de la signature. */
    static int ageLimitePremierEmploi(Sexe sexe, LocalDate signature) {
        return femmeDes2027(sexe, signature) ? 40 : 35;
    }

    /**
     * Loi 2026/006 du 24 decembre 2026, article 105. Le texte ne dit rien des contrats signes avant : ils gardent
     * l'ancienne regle, pour ne pas dispenser un commerce de charges qu'il devrait.
     */
    private static boolean femmeDes2027(Sexe sexe, LocalDate signature) {
        return sexe == Sexe.F && signature.getYear() >= 2027;
    }

    public int anciennete(LocalDate jour) {
        return jour.isBefore(embauche) ? 0 : Period.between(embauche, jour).getYears();
    }

    /** Present au moins un jour entre ces deux dates. */
    public boolean present(LocalDate debut, LocalDate fin) {
        return !embauche.isAfter(fin) && (sortie == null || !sortie.isBefore(debut));
    }
}
