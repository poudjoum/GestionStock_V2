package com.jumpy.tech.gestionstock.gestiondestock.repository;

import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.ReglementFournisseur;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ReglementFournisseurRepository extends JpaRepository<ReglementFournisseur, Long> {

    List<ReglementFournisseur> findAllByIdFactureOrderByJourAscIdAsc(Long idFacture);

    List<ReglementFournisseur> findAllByIdEntrepriseOrderByJourAscIdAsc(Long idEntreprise);

    boolean existsByIdMouvementCaisse(Long idMouvementCaisse);
}
