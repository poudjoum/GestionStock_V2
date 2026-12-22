package com.jumpy.tech.gestionstock.gestiondestock.repository;

import com.jumpy.tech.gestionstock.gestiondestock.paie.BulletinPaie;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface BulletinPaieRepository extends JpaRepository<BulletinPaie, Long> {

    List<BulletinPaie> findAllByIdPeriodeOrderByNomAsc(Long idPeriode);

    List<BulletinPaie> findAllByIdPeriodeIn(Collection<Long> idPeriodes);

    List<BulletinPaie> findAllByIdEmployeOrderByIdDesc(Long idEmploye);
}
