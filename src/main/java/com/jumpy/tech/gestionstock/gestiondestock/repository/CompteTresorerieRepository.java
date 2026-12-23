package com.jumpy.tech.gestionstock.gestiondestock.repository;

import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.CompteTresorerie;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CompteTresorerieRepository extends JpaRepository<CompteTresorerie, Long> {

    List<CompteTresorerie> findAllByIdEntrepriseOrderById(Long idEntreprise);

    Optional<CompteTresorerie> findByIdAndIdEntreprise(Long id, Long idEntreprise);
}
