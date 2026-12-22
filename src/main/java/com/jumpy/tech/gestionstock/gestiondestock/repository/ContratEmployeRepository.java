package com.jumpy.tech.gestionstock.gestiondestock.repository;

import com.jumpy.tech.gestionstock.gestiondestock.rh.ContratEmploye;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface ContratEmployeRepository extends JpaRepository<ContratEmploye, Long> {

    /** Du plus recent au plus ancien. */
    List<ContratEmploye> findAllByIdEmployeInOrderByDebutDesc(Collection<Long> idEmployes);
}
