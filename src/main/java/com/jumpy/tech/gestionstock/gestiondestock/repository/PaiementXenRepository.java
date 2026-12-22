package com.jumpy.tech.gestionstock.gestiondestock.repository;

import com.jumpy.tech.gestionstock.gestiondestock.xen.PaiementXen;
import com.jumpy.tech.gestionstock.gestiondestock.xen.StatutPaiementXen;
import com.jumpy.tech.gestionstock.gestiondestock.xen.UsageXen;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PaiementXenRepository extends JpaRepository<PaiementXen, Long> {

    /** Sous verrou : la caisse qui interroge et la reprise automatique n'ecrivent qu'un reglement. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PaiementXen p where p.id = :id")
    Optional<PaiementXen> verrouiller(@Param("id") Long id);

    List<PaiementXen> findAllByStatutOrderByIdAsc(StatutPaiementXen statut);

    Optional<PaiementXen> findFirstByIdFactureAndStatut(Long idFacture, StatutPaiementXen statut);

    Optional<PaiementXen> findFirstByIdEntrepriseAndUsageAndStatut(Long idEntreprise, UsageXen usage,
                                                                    StatutPaiementXen statut);

    boolean existsByIdFactureAndStatut(Long idFacture, StatutPaiementXen statut);

    Optional<PaiementXen> findFirstByIdReglement(Long idReglement);

    @Query("select p from PaiementXen p where p.idEntreprise = :idEntreprise"
            + " and (p.reference in :references or p.referenceRemboursement in :references)")
    List<PaiementXen> parReferences(@Param("idEntreprise") Long idEntreprise,
                                    @Param("references") Collection<String> references);
}
