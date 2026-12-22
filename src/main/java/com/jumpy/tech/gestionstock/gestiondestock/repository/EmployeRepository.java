package com.jumpy.tech.gestionstock.gestiondestock.repository;

import com.jumpy.tech.gestionstock.gestiondestock.rh.Employe;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface EmployeRepository extends JpaRepository<Employe, Long> {

    @EntityGraph(attributePaths = "enfants")
    List<Employe> findAllByIdEntrepriseOrderByNomAscPrenomsAsc(Long idEntreprise);

    @EntityGraph(attributePaths = "enfants")
    Optional<Employe> findByIdAndIdEntreprise(Long id, Long idEntreprise);

    boolean existsByIdEntrepriseAndMatriculeIgnoreCase(Long idEntreprise, String matricule);

    long countByIdEntreprise(Long idEntreprise);

    boolean existsByIdUtilisateur(Long idUtilisateur);

    @org.springframework.data.jpa.repository.Query(nativeQuery = true, value =
            "select h.id_utilisateur from compte_hors_personnel h where h.id_utilisateur in (:ids)")
    List<Long> ecartes(@org.springframework.data.repository.query.Param("ids") java.util.Collection<Long> ids);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query(nativeQuery = true, value =
            "insert into compte_hors_personnel (id_utilisateur) values (:id) on conflict do nothing")
    void ecarter(@org.springframework.data.repository.query.Param("id") Long id);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query(nativeQuery = true, value =
            "delete from compte_hors_personnel where id_utilisateur = :id")
    void reprendre(@org.springframework.data.repository.query.Param("id") Long id);
}
