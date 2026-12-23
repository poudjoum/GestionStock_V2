package com.jumpy.tech.gestionstock.gestiondestock.repository;

import com.jumpy.tech.gestionstock.gestiondestock.fiscal.Depense;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface DepenseRepository extends JpaRepository<Depense, Long> {
    Optional<Depense> findByIdAndIdEntreprise(Long id, Long idEntreprise);

    List<Depense> findAllByIdEntrepriseAndJourBetweenOrderByJourDescIdDesc(Long idEntreprise, LocalDate debut, LocalDate fin);

    List<Depense> findAllByIdEntreprise(Long idEntreprise);

    Optional<Depense> findByIdFactureFournisseur(Long idFactureFournisseur);
}
