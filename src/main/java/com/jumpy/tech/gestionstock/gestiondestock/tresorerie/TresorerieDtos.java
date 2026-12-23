package com.jumpy.tech.gestionstock.gestiondestock.tresorerie;

import com.jumpy.tech.gestionstock.gestiondestock.entities.EtatCommande;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.CategorieDepense;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.RegimeFiscal;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class TresorerieDtos {

    private TresorerieDtos() {
    }

    /** `recoit` : les moyens de paiement dont l'argent tombe aujourd'hui sur ce compte. */
    public record CompteDto(Long id, String nom, TypeCompte type, String numero, BigDecimal soldeDepart, LocalDate depuis,
                            boolean ferme, List<ModeReglement> recoit, BigDecimal solde) {
    }

    /** De l'argent dont on ne sait pas sur quel compte il est tombe. */
    public record SansCompteDto(ModeReglement moyen, BigDecimal entrees, BigDecimal sorties) {
    }

    public record ComptesDto(List<CompteDto> comptes, BigDecimal total, List<SansCompteDto> sansCompte) {
    }

    public enum Nature {
        ENCAISSEMENT, SORTIE_CAISSE, VERSEMENT, ECART_CAISSE, DEPENSE, FOURNISSEUR, SALAIRE, AVANCE,
        TRANSFERT, APPORT, RETRAIT, ETAT, AJUSTEMENT
    }

    /** `idOperation` : la ligne se retire d'ici ; les autres se corrigent la ou elles sont nees. */
    public record LigneReleveDto(LocalDate jour, Nature nature, String libelle, BigDecimal montant, BigDecimal solde, Long idOperation) {
    }

    public record ReleveDto(CompteDto compte, LocalDate debut, LocalDate fin, BigDecimal soldeDebut, BigDecimal entrees,
                            BigDecimal sorties, BigDecimal soldeFin, List<LigneReleveDto> lignes) {
    }

    public record OperationDto(Long id, TypeOperation type, LocalDate jour, Long idCompte, Long idCompteDestination,
                               BigDecimal montant, String motif, String reference) {
    }

    public enum EtatFactureFournisseur {
        A_PAYER, PARTIELLE, EN_RETARD, PAYEE
    }

    public record FactureFournisseurDto(Long id, Long idFournisseur, String fournisseur, Long idCommande, String codeCommande,
                                        String numero, LocalDate jour, LocalDate echeance, CategorieDepense categorie, String libelle,
                                        BigDecimal montantTtc, BigDecimal montantTva, BigDecimal precompte, String niuFournisseur,
                                        boolean factureElectronique, RetenueSource retenue, BigDecimal montantRetenue,
                                        BigDecimal netAPayer, List<String> alertes, boolean dejaPayee, BigDecimal paye, BigDecimal reste,
                                        EtatFactureFournisseur etat, List<ReglementFournisseurDto> reglements) {
    }

    /**
     * `idSession` : le tiroir ouvert ou l'argent est pris. `confirme` : payer en especes malgre l'impot
     * perdu. Les deux ne servent qu'a l'aller.
     */
    public record ReglementFournisseurDto(Long id, Long idCompte, String compte, LocalDate jour, BigDecimal montant,
                                          ModeReglement moyen, String reference, Long idSession, boolean confirme, boolean duTiroir) {
    }

    /** De la marchandise recue dont la facture n'est pas encore notee. */
    public record AFacturerDto(Long idCommande, String code, Long idFournisseur, String fournisseur, LocalDate jour,
                               EtatCommande etat, BigDecimal montant) {
    }

    public record FacturesDto(List<FactureFournisseurDto> factures, List<AFacturerDto> aFacturer, BigDecimal du,
                              BigDecimal enRetard, BigDecimal nonFacture, BigDecimal precompteAnnee,
                              List<RetenueAReverserDto> retenues, RegimeFiscal regime, boolean honorairesARetenir) {
    }

    /** Ce qui a ete retenu sur les paiements d'un mois, et ce qui en a deja ete verse aux impots. */
    public record RetenueAReverserDto(RetenueSource retenue, LocalDate mois, LocalDate echeance, BigDecimal montant,
                                      BigDecimal verse, BigDecimal reste, boolean enRetard) {
    }

    public record ReversementDto(RetenueSource retenue, LocalDate mois, Long idCompte, LocalDate jour, String reference) {
    }

    /** `dejaPayees` : reglees avant le suivi des comptes. Sinon, elles restent dues. */
    public record RepriseDto(List<Long> commandes, boolean dejaPayees) {
    }

    public record TiroirOuvertDto(Long idSession, String caissier, String site, Instant ouverteLe) {
    }
}
