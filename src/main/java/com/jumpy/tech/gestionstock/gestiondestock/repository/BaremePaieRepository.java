package com.jumpy.tech.gestionstock.gestiondestock.repository;

import com.jumpy.tech.gestionstock.gestiondestock.paie.BaremePaie;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface BaremePaieRepository extends JpaRepository<BaremePaie, Long> {

    Optional<BaremePaie> findFirstByEffetLeLessThanEqualOrderByEffetLeDesc(LocalDate jour);

    Optional<BaremePaie> findByEffetLe(LocalDate effetLe);

    List<BaremePaie> findAllByOrderByEffetLeDesc();
}
