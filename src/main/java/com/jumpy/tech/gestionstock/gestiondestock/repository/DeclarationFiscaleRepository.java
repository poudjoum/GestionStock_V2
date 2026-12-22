package com.jumpy.tech.gestionstock.gestiondestock.repository;

import com.jumpy.tech.gestionstock.gestiondestock.fiscal.DeclarationFiscale;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DeclarationFiscaleRepository extends JpaRepository<DeclarationFiscale, Long> {
    Optional<DeclarationFiscale> findByIdAndIdEntreprise(Long id, Long idEntreprise);

    List<DeclarationFiscale> findAllByIdEntrepriseOrderByDebut(Long idEntreprise);
}
