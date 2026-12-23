package com.jumpy.tech.gestionstock.gestiondestock.repository;

import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.FactureFournisseur;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.List;
import java.util.Optional;

public interface FactureFournisseurRepository extends JpaRepository<FactureFournisseur, Long> {

    List<FactureFournisseur> findAllByIdEntrepriseOrderByJourDescIdDesc(Long idEntreprise);

    boolean existsByIdFournisseurAndNumeroIgnoreCaseAndIdNot(Long idFournisseur, String numero, Long id);

    /** Verrouillee : deux paiements simultanes ne depassent pas le montant de la facture. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<FactureFournisseur> findByIdAndIdEntreprise(Long id, Long idEntreprise);
}
