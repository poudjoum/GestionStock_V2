package com.jumpy.tech.gestionstock.gestiondestock.repository;

import com.jumpy.tech.gestionstock.gestiondestock.paie.AvanceSalaire;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface AvanceSalaireRepository extends JpaRepository<AvanceSalaire, Long> {

    List<AvanceSalaire> findAllByIdEmployeInAndAnnuleeFalseOrderByVerseeLeAscIdAsc(Collection<Long> idEmployes);

    /** Ce que les bulletins ont repris, avance par avance : [idAvance, somme]. */
    @Query("select r.idAvance, sum(r.montant) from BulletinPaie b join b.reprises r"
            + " where b.idEmploye in :idEmployes group by r.idAvance")
    List<Object[]> reprisesParAvance(@Param("idEmployes") Collection<Long> idEmployes);
}
