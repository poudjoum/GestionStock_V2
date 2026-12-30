package com.jumpy.tech.gestionstock.gestiondestock.repository;

import com.jumpy.tech.gestionstock.gestiondestock.entities.Reglement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface ReglementRepository extends JpaRepository<Reglement, Long> {

    /**
     * Le montant d'un reglement tel qu'il pese dans le tiroir. Les especes a 5 F pres : la piece de
     * 5 F est la plus petite en circulation, le caissier rend ou encaisse l'arrondi. Le cheque au
     * franc pres : il est ecrit pour son montant, sans les centimes que la facture peut porter. Le
     * timbre y est aussi, jusqu'a ce que le commerce le reverse a l'Etat.
     */
    String MONTANT_AU_TIROIR = "case "
            + "when r.mode = com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement.ESPECES "
            + "then round(r.montant / 5, 0) * 5 + r.timbre "
            + "when r.mode = com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement.CHEQUE "
            + "then round(r.montant, 0) "
            + "else r.montant end";

    List<Reglement> findAllByFactureIdOrderByDateReglementAsc(Long idFacture);

    /** Ce qui a ete encaisse sur une facture. `coalesce` : une facture sans reglement vaut zero. */
    @Query("select coalesce(sum(r.montant), 0) from Reglement r where r.facture.id = :idFacture")
    BigDecimal totalReglePour(@Param("idFacture") Long idFacture);

    /**
     * Ce que les bons d'achat ont regle sur une facture. Cette part ne rapporte pas de points :
     * c'est le magasin qui l'a offerte, pas le client qui l'a payee.
     */
    @Query("select coalesce(sum(r.montant), 0) from Reglement r where r.facture.id = :idFacture"
            + " and r.mode = com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement.BON_ACHAT")
    BigDecimal totalRegleParBonsPour(@Param("idFacture") Long idFacture);

    /**
     * Les totaux de plusieurs factures en une requete.
     *
     * Une liste de factures affiche le reste a payer de chacune : les interroger une par une
     * ferait une requete par ligne, ce que personne ne remarque sur dix factures et que tout le
     * monde subit sur mille.
     */
    @Query("select r.facture.id, coalesce(sum(r.montant), 0) from Reglement r " +
            "where r.facture.id in :idsFactures group by r.facture.id")
    List<Object[]> totauxRegles(@Param("idsFactures") Collection<Long> idsFactures);

    boolean existsByFactureId(Long idFacture);

    /** Le timbre remis avec les paiements d'une facture. */
    @Query("select coalesce(sum(r.timbre), 0) from Reglement r where r.facture.id = :idFacture")
    BigDecimal timbrePour(@Param("idFacture") Long idFacture);

    /** Les paiements en especes d'une facture depuis que le timbre existe, les plus recents d'abord. */
    @Query("select r from Reglement r where r.facture.id = :idFacture and r.dateReglement >= :depuis "
            + "and r.mode = com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement.ESPECES "
            + "order by r.dateReglement desc, r.id desc")
    List<Reglement> especesDepuis(@Param("idFacture") Long idFacture, @Param("depuis") Instant depuis);

    /**
     * Ce qui est entre sur une periode, regroupe par moyen de paiement.
     *
     * Deux requetes plutot qu'un `:idEntreprise is null` dans la clause : un parametre nul dont
     * PostgreSQL ne peut pas deduire le type fait echouer la requete, et la lisibilite y gagne.
     */
    @Query("select r.mode, coalesce(sum(r.montant + r.timbre), 0), count(r) from Reglement r " +
            "where r.dateReglement >= :debut and r.dateReglement < :fin " +
            "and r.idEntreprise = :idEntreprise group by r.mode order by r.mode")
    List<Object[]> totauxParModePourEntreprise(@Param("debut") Instant debut,
                                               @Param("fin") Instant fin,
                                               @Param("idEntreprise") Long idEntreprise);

    /** La meme chose, pour la caisse d'un magasin : celui ou la vente a eu lieu. */
    @Query("select r.mode, coalesce(sum(r.montant + r.timbre), 0), count(r) from Reglement r " +
            "where r.dateReglement >= :debut and r.dateReglement < :fin " +
            "and r.facture.vente.site.id = :idSite group by r.mode order by r.mode")
    List<Object[]> totauxParModePourSite(@Param("debut") Instant debut, @Param("fin") Instant fin,
                                         @Param("idSite") Long idSite);

    @Query("select r.mode, coalesce(sum(r.montant + r.timbre), 0), count(r) from Reglement r " +
            "where r.dateReglement >= :debut and r.dateReglement < :fin group by r.mode order by r.mode")
    List<Object[]> totauxParMode(@Param("debut") Instant debut, @Param("fin") Instant fin);

    /**
     * Le detail d'une periode. Borne haute exclue, comme pour les totaux ci-dessus : le derive
     * `Between` de Spring Data inclut les deux bornes, et les deux lectures d'une meme journee ne
     * se recouperaient plus.
     */
    @Query("select r from Reglement r where r.dateReglement >= :debut and r.dateReglement < :fin " +
            "and r.idEntreprise = :idEntreprise order by r.dateReglement desc")
    Page<Reglement> detailPourEntreprise(@Param("debut") Instant debut, @Param("fin") Instant fin,
                                         @Param("idEntreprise") Long idEntreprise, Pageable pageable);

    @Query("select r from Reglement r where r.dateReglement >= :debut and r.dateReglement < :fin " +
            "and r.facture.vente.site.id = :idSite order by r.dateReglement desc")
    Page<Reglement> detailPourSite(@Param("debut") Instant debut, @Param("fin") Instant fin,
                                   @Param("idSite") Long idSite, Pageable pageable);

    @Query("select r from Reglement r where r.dateReglement >= :debut and r.dateReglement < :fin " +
            "order by r.dateReglement desc")
    Page<Reglement> detail(@Param("debut") Instant debut, @Param("fin") Instant fin, Pageable pageable);

    /**
     * Ce qui est entre dans un tiroir, par moyen de paiement.
     *
     * Les especes et les cheques comptent pour ce qui a change de main (voir MONTANT_AU_TIROIR). La
     * facture garde ses centimes (2 443,40), mais le client a donne 2 445 et le tiroir les
     * contient. Sommer les montants exacts creusait a chaque vente un ecart que le caissier ne
     * pouvait pas compter. L'arrondi se fait vente par vente, comme au comptoir — pas sur le total.
     */
    /** Les encaissements d'un tiroir, les plus recents d'abord. */
    List<Reglement> findAllBySessionIdOrderByDateReglementDesc(Long idSession);

    @Query("select r.mode, coalesce(sum(" + MONTANT_AU_TIROIR + "), 0), count(r) from Reglement r "
            + "where r.session.id = :idSession group by r.mode order by r.mode")
    List<Object[]> totauxParModePourSession(@Param("idSession") Long idSession);

    /**
     * Ce qui est arrive dans un tiroir apres un instant — une vente faite hors ligne, synchronisee
     * apres la validation. Les bons d'achat n'en sont pas : aucun argent n'est entre.
     */
    @Query("select coalesce(sum(" + MONTANT_AU_TIROIR + "), 0), count(r) from Reglement r "
            + "where r.session.id = :idSession and r.creationDate > :apres "
            + "and r.mode <> com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement.BON_ACHAT")
    List<Object[]> arrivesApres(@Param("idSession") Long idSession, @Param("apres") Instant apres);

    /**
     * Ce qui est entre sans tiroir sur une periode : les encaissements d'avant les sessions, ceux du
     * bureau (virement, mobile money), ceux d'un caissier qui n'avait pas ouvert sa caisse.
     */
    @Query("select r.mode, coalesce(sum(r.montant + r.timbre), 0), count(r) from Reglement r "
            + "where r.session is null and r.idEntreprise = :idEntreprise "
            + "and (:idSite is null or r.facture.vente.site.id = :idSite) "
            + "and r.dateReglement >= :debut and r.dateReglement < :fin group by r.mode order by r.mode")
    List<Object[]> horsSession(@Param("idEntreprise") Long idEntreprise, @Param("idSite") Long idSite,
                               @Param("debut") Instant debut, @Param("fin") Instant fin);
}
