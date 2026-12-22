package com.jumpy.tech.gestionstock.gestiondestock.rh;

import com.jumpy.tech.gestionstock.gestiondestock.entities.ERole;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Ce qui entre et sort de l'API des ressources humaines. Aucun montant n'y figure, et c'est voulu. */
public final class RhDtos {

    private RhDtos() {
    }

    public record EtatRhDto(boolean active) {
    }

    public record ContratDto(Long id, TypeContrat type, LocalDate debut, LocalDate fin, LocalDate finEssai, String poste,
                             String categorie, String echelon, BigDecimal heuresHebdo) {
        static ContratDto de(ContratEmploye c) {
            return new ContratDto(c.getId(), c.getType(), c.getDebut(), c.getFin(), c.getFinEssai(), c.getPoste(),
                    c.getCategorie(), c.getEchelon(), c.getHeuresHebdo());
        }
    }

    /** La fiche a enregistrer. Le contrat n'est lu qu'a la creation ; ensuite, il a ses propres routes. */
    public record DossierDto(String matricule, String nom, String prenoms, Sexe sexe, LocalDate dateNaissance,
                             String lieuNaissance, String numeroCni, String numeroCnps, String niu, String telephone,
                             String email, String adresse, String situation, String contactUrgence, Long idSite,
                             List<LocalDate> enfants, LocalDate embauche, BigDecimal congesReprise,
                             LocalDate congesRepriseLe, LocalDate carteInvaliditeAu, LocalDate premierEmploiLe,
                             ContratDto contrat) {
    }

    public record EmployeDto(Long id, String matricule, String nom, String prenoms, Sexe sexe, LocalDate dateNaissance,
                             String lieuNaissance, String numeroCni, String numeroCnps, String niu, String telephone,
                             String email, String adresse, String situation, String contactUrgence, Long idSite,
                             String nomSite, List<LocalDate> enfants, LocalDate embauche, int anciennete,
                             LocalDate sortie, MotifSortie motifSortie, BigDecimal congesReprise,
                             LocalDate congesRepriseLe, LocalDate carteInvaliditeAu, LocalDate premierEmploiLe,
                             ContratDto contrat, List<ContratDto> contrats,
                             SoldeConges conges, List<String> alertes, Long idUtilisateur, String compte) {
    }

    /**
     * Un membre de l'equipe sans dossier d'employe. `idEmployeProbable` : un dossier sans compte qui
     * lui ressemble — a proposer, jamais a relier d'office. `ecarte` : le commerce a dit que ce n'est
     * pas un employe.
     */
    public record MembreDto(Long idUtilisateur, String compte, String nom, String prenoms, List<ERole> roles,
                            String telephone, String email, String adresse, LocalDate dateNaissance, Long idSite,
                            Long idEmployeProbable, boolean ecarte) {
    }

    public record SortieDto(LocalDate date, MotifSortie motif) {
    }

    /** `jours` et `paye` absents : le calendrier et l'usage decident. */
    public record DemandeCongeDto(TypeConge type, LocalDate debut, LocalDate fin, BigDecimal jours, Boolean paye,
                                  String motif) {
    }

    public record CongeDto(Long id, Long idEmploye, String nomEmploye, TypeConge type, LocalDate debut, LocalDate fin,
                           BigDecimal jours, boolean paye, String motif) {
    }
}
