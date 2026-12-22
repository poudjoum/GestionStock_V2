package com.jumpy.tech.gestionstock.gestiondestock.repository;

import com.jumpy.tech.gestionstock.gestiondestock.paie.ReglagesPaie;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ReglagesPaieRepository extends JpaRepository<ReglagesPaie, Long> {

    Optional<ReglagesPaie> findByIdEntreprise(Long idEntreprise);
}
