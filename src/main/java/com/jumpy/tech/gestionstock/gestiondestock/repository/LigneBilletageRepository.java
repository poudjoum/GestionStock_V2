package com.jumpy.tech.gestionstock.gestiondestock.repository;

import com.jumpy.tech.gestionstock.gestiondestock.entities.LigneBilletage;
import com.jumpy.tech.gestionstock.gestiondestock.entities.MomentBilletage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LigneBilletageRepository extends JpaRepository<LigneBilletage, Long> {

    /** Le billetage d'un moment, des grosses coupures aux petites, dans l'ordre ou l'on compte. */
    List<LigneBilletage> findAllBySessionIdAndMomentOrderByCoupureDesc(Long idSession, MomentBilletage moment);
}
