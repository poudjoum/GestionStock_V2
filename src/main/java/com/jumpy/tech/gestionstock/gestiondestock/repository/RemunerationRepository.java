package com.jumpy.tech.gestionstock.gestiondestock.repository;

import com.jumpy.tech.gestionstock.gestiondestock.paie.Remuneration;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface RemunerationRepository extends JpaRepository<Remuneration, Long> {

    /** De la plus recente a la plus ancienne. */
    List<Remuneration> findAllByIdEmployeInOrderByEffetLeDesc(Collection<Long> idEmployes);
}
