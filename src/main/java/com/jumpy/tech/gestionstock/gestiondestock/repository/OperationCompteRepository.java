package com.jumpy.tech.gestionstock.gestiondestock.repository;

import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.OperationCompte;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OperationCompteRepository extends JpaRepository<OperationCompte, Long> {

    Optional<OperationCompte> findByIdAndIdEntreprise(Long id, Long idEntreprise);

    List<OperationCompte> findAllByIdEntrepriseAndRetenueIsNotNull(Long idEntreprise);
}
