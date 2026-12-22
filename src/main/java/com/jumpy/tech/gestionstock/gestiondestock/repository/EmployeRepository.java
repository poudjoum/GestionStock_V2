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
}
