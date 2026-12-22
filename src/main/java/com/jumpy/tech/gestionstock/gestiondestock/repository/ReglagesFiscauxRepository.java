package com.jumpy.tech.gestionstock.gestiondestock.repository;

import com.jumpy.tech.gestionstock.gestiondestock.fiscal.ReglagesFiscaux;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ReglagesFiscauxRepository extends JpaRepository<ReglagesFiscaux, Long> {
    Optional<ReglagesFiscaux> findByIdEntreprise(Long idEntreprise);
}
