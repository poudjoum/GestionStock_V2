package com.jumpy.tech.gestionstock.gestiondestock.repository;

import com.jumpy.tech.gestionstock.gestiondestock.paie.PeriodePaie;
import com.jumpy.tech.gestionstock.gestiondestock.paie.StatutPeriode;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface PeriodePaieRepository extends JpaRepository<PeriodePaie, Long> {

    Optional<PeriodePaie> findByIdAndIdEntreprise(Long id, Long idEntreprise);

    /** Sous verrou : valider et recalculer en meme temps figerait un bulletin a moitie refait. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PeriodePaie p where p.id = :id and p.idEntreprise = :idEntreprise")
    Optional<PeriodePaie> verrouiller(@Param("id") Long id, @Param("idEntreprise") Long idEntreprise);

    List<PeriodePaie> findAllByIdEntrepriseOrderByMoisDesc(Long idEntreprise);

    boolean existsByIdEntrepriseAndStatutAndMoisBetween(Long idEntreprise, StatutPeriode statut, LocalDate de, LocalDate a);

    boolean existsByIdEntrepriseAndMoisAfter(Long idEntreprise, LocalDate mois);
}
