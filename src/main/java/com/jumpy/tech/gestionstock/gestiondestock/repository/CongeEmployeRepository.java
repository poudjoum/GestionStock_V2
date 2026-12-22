package com.jumpy.tech.gestionstock.gestiondestock.repository;

import com.jumpy.tech.gestionstock.gestiondestock.rh.CongeEmploye;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface CongeEmployeRepository extends JpaRepository<CongeEmploye, Long> {

    List<CongeEmploye> findAllByIdEmployeInAndAnnuleFalseOrderByDebutDesc(Collection<Long> idEmployes);
}
