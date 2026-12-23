package com.jumpy.tech.gestionstock.gestiondestock.repository;

import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.AffectationMoyen;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AffectationMoyenRepository extends JpaRepository<AffectationMoyen, Long> {

    List<AffectationMoyen> findAllByIdEntrepriseOrderByDepuis(Long idEntreprise);
}
