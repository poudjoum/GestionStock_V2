package com.jumpy.tech.gestionstock.gestiondestock.repository;

import com.jumpy.tech.gestionstock.gestiondestock.entities.MouvementCaisse;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MouvementCaisseRepository extends JpaRepository<MouvementCaisse, Long> {

    List<MouvementCaisse> findAllBySessionIdOrderByDateMouvementAsc(Long idSession);
}
