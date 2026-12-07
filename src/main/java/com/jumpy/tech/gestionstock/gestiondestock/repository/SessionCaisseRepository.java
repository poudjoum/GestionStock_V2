package com.jumpy.tech.gestionstock.gestiondestock.repository;

import com.jumpy.tech.gestionstock.gestiondestock.entities.SessionCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.entities.StatutSessionCaisse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface SessionCaisseRepository extends JpaRepository<SessionCaisse, Long> {

    /** Le tiroir ouvert d'un caissier : il n'en a qu'un a la fois, l'index unique y veille. */
    Optional<SessionCaisse> findByIdCaissierAndStatut(Long idCaissier, StatutSessionCaisse statut);

    /**
     * Les tiroirs d'un caissier, dans un magasin, ouverts a cet instant-la — y compris ceux fermes
     * depuis. C'est ainsi qu'une vente faite hors ligne retrouve le tiroir ou l'argent est entre,
     * meme si elle arrive au serveur apres la cloture.
     *
     * Une liste et non un seul : deux sessions ne se chevauchent pas en principe, mais une base
     * qui en contiendrait ne doit pas faire echouer un encaissement. Le plus recent passe devant.
     */
    @Query("select s from SessionCaisse s where s.idCaissier = :idCaissier and s.site.id = :idSite"
            + " and s.ouverteLe <= :quand and (s.clotureeLe is null or s.clotureeLe > :quand)"
            + " order by s.ouverteLe desc")
    List<SessionCaisse> couvrant(@Param("idCaissier") Long idCaissier, @Param("idSite") Long idSite,
                                 @Param("quand") Instant quand);

    /** Les tiroirs d'une entreprise, du plus recent au plus ancien, chaque filtre facultatif. */
    @Query("select s from SessionCaisse s where s.idEntreprise = :idEntreprise"
            + " and (:statut is null or s.statut = :statut)"
            + " and (:idSite is null or s.site.id = :idSite)"
            + " and (:idCaissier is null or s.idCaissier = :idCaissier)"
            + " order by s.ouverteLe desc")
    Page<SessionCaisse> rechercher(@Param("idEntreprise") Long idEntreprise,
                                   @Param("statut") StatutSessionCaisse statut,
                                   @Param("idSite") Long idSite,
                                   @Param("idCaissier") Long idCaissier,
                                   Pageable pageable);

    /** Les tiroirs ouverts dans une journee, magasin par magasin, dans l'ordre ou ils ont ouvert. */
    @Query("select s from SessionCaisse s where s.idEntreprise = :idEntreprise"
            + " and (:idSite is null or s.site.id = :idSite)"
            + " and s.ouverteLe >= :debut and s.ouverteLe < :fin"
            + " order by s.site.nom, s.ouverteLe")
    List<SessionCaisse> ouvertesEntre(@Param("idEntreprise") Long idEntreprise, @Param("idSite") Long idSite,
                                      @Param("debut") Instant debut, @Param("fin") Instant fin);
}
