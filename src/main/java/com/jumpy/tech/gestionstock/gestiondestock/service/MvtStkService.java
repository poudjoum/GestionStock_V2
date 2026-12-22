package com.jumpy.tech.gestionstock.gestiondestock.service;

import com.jumpy.tech.gestionstock.gestiondestock.dto.MvtStkDto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Mouvements de stock.
 *
 * Cette couche manquait entierement : l'entite MvtStk et son repository existaient depuis le
 * premier commit, sans que rien ne les ecrive ni ne les lise. Une vente ne retirait donc aucune
 * quantite du magasin, et le stock disponible d'un article n'etait calcule nulle part.
 */
public interface MvtStkService {

    /**
     * Entrees moins sorties, dans le site actif — ou dans tous les sites, hors de toute entreprise.
     * Zero si l'article n'a jamais bouge.
     */
    BigDecimal stockReelArticle(Long idArticle);

    /** Le stock de l'article dans ce site. */
    BigDecimal stockReelDansSite(Long idArticle, Long idSite);

    /** Le stock de l'article site par site : ou est la marchandise. */
    List<com.jumpy.tech.gestionstock.gestiondestock.dto.StockSiteDto> stocksParSite(Long idArticle);

    /** Ce que le comptoir du site actif peut vendre, article par article. */
    List<com.jumpy.tech.gestionstock.gestiondestock.dto.DisponibleDto> disponiblesAuComptoir();

    /** L'historique d'un article, du plus recent au plus ancien. */
    List<MvtStkDto> mvtStkArticle(Long idArticle);

    MvtStkDto entreeStock(MvtStkDto dto);

    /**
     * Refuse la sortie si elle depasse le stock reel : accepter revient a inscrire en magasin une
     * quantite negative, que le comptoir decouvrirait en cherchant une marchandise absente.
     */
    MvtStkDto sortieStock(MvtStkDto dto);

    /**
     * Une sortie qui a deja eu lieu ailleurs : on l'enregistre telle qu'elle s'est produite.
     *
     * Deux differences avec `sortieStock`, et une seule raison : la marchandise est deja partie.
     *
     * La date est celle de la sortie, pas celle de l'enregistrement — une vente de 9 h
     * synchronisee a midi doit peser sur la caisse de 9 h.
     *
     * Le stock ne s'y oppose pas. Deux caisses vendent hors ligne le dernier sac de ciment ; la
     * seconde synchronise et serait refusee, alors que le sac est parti. Refuser n'empecherait
     * rien : cela effacerait seulement la trace de ce qui a eu lieu. Le stock passe donc sous
     * zero, et c'est precisement le signal qu'un inventaire est a faire sur cet article.
     *
     * Cette methode n'est jamais atteinte par une route HTTP. Les deux routes publiques de
     * mouvement restent datees par le serveur et opposables au stock : laisser un appelant
     * quelconque antidater une sortie permettrait de fabriquer un stock qui n'a jamais existe.
     */
    MvtStkDto sortieConstatee(MvtStkDto dto, java.time.Instant quand);

    /**
     * Rattrape l'ecart constate au comptage d'un inventaire.
     *
     * Le sens vient du signe de l'ecart : positif, il manquait de la marchandise au logiciel ;
     * negatif, il en croyait avoir plus qu'il n'y en a. Un ecart nul ne produit rien.
     *
     * Ce mouvement ne s'oppose jamais au stock, contrairement a une sortie ordinaire. C'est le
     * point du comptage : si le logiciel croit avoir trois unites et qu'on n'en trouve aucune, il
     * faut sortir trois unites d'un stock qui, du point de vue de l'etagere, n'existe pas. Refuser
     * n'empecherait rien — cela laisserait seulement le logiciel dans son erreur.
     */
    MvtStkDto corrigerAuComptage(Long idArticle, java.math.BigDecimal ecart);

    /** Le meme rattrapage, dans le site compte par l'inventaire. */
    MvtStkDto corrigerAuComptage(Long idArticle, java.math.BigDecimal ecart, Long idSite);
}
