package com.jumpy.tech.gestionstock.gestiondestock.fiscal;

import com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Ce que l'API echange pour les impots et le bilan. */
public final class FiscalDtos {

    private FiscalDtos() {
    }

    public record EtatFiscalDto(boolean active) {
    }

    /** `enregistres` faux : ce sont des propositions, rien ne se calcule encore. */
    public record ReglagesFiscauxDto(boolean enregistres, RegimeFiscal regime, ActiviteFiscale activite, CentreImpots centre,
                                     boolean societe, boolean adherentCga, boolean igsTrimestriel, boolean salairesMensuels,
                                     LocalDate depuis, BigDecimal creditTva, BigDecimal ventesAvant, BigDecimal ventesAnneePrecedente) {
    }

    /** Les ventes que l'outil connait avant un mois : depuis janvier, et l'annee d'avant (nulle si aucune). */
    public record VentesConnuesDto(BigDecimal avant, BigDecimal anneePrecedente) {
    }

    public record DepenseDto(Long id, LocalDate jour, CategorieDepense categorie, String libelle, String fournisseur,
                             String niuFournisseur, BigDecimal montantTtc, BigDecimal montantTva, ModeReglement moyen,
                             String reference, boolean factureElectronique, BigDecimal tvaDeductible, LocalDate moisTva,
                             String tvaRefusee, Long idCompte, Long idFactureFournisseur) {
    }

    public record CategorieDto(CategorieDepense code, String libelle, boolean charge) {
    }

    /**
     * Une declaration. `montant` nul : il n'y a rien a chiffrer ici, `note` dit pourquoi.
     * `montantActuel` n'est rempli que si les chiffres ont change depuis qu'elle est notee faite.
     */
    public record DeclarationDto(Long id, TypeDeclaration type, String titre, LocalDate debut, LocalDate fin, LocalDate echeance,
                                 EtatDeclaration etat, BigDecimal montant, BigDecimal creditReporte, List<LigneDeclaration> lignes,
                                 String note, LocalDate faiteLe, String reference, BigDecimal montantActuel) {
    }

    public record EcheancierDto(boolean configure, RegimeFiscal regime, BigDecimal ventesAnnee, BigDecimal plafond,
                                List<DeclarationDto> declarations, List<String> alertes) {
    }

    public record FaiteDto(TypeDeclaration type, LocalDate debut, LocalDate faiteLe, String reference) {
    }

    public enum PeriodeBilan {
        MOIS, TRIMESTRE, ANNEE
    }

    /** VENTES, MARGE, RESULTAT et NET sont des totaux ; le reste vient en moins. */
    public record PosteDto(String code, String libelle, boolean total, BigDecimal montant, BigDecimal precedent,
                           List<BigDecimal> parMois) {
    }

    public record BilanDto(LocalDate debut, LocalDate fin, LocalDate debutPrecedent, LocalDate finPrecedente, boolean enCours,
                           List<LocalDate> mois, List<PosteDto> postes, List<PosteDto> horsResultat, List<String> alertes) {
    }
}
