package com.jumpy.tech.gestionstock.gestiondestock.repository;

import com.jumpy.tech.gestionstock.gestiondestock.entities.PaiementAbonnement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PaiementAbonnementRepository extends JpaRepository<PaiementAbonnement, Long> {

    /** L'historique d'un commerce, le plus recent d'abord. */
    List<PaiementAbonnement> findAllByIdEntrepriseOrderByPayeLeDescIdDesc(Long idEntreprise);
}
