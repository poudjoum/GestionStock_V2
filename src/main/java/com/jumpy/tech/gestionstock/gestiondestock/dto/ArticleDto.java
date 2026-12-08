package com.jumpy.tech.gestionstock.gestiondestock.dto;

import com.jumpy.tech.gestionstock.gestiondestock.entities.Article;
import com.jumpy.tech.gestionstock.gestiondestock.entities.UniteMesure;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Builder
@NoArgsConstructor
@AllArgsConstructor
@Data
public class ArticleDto {
    private Long Id;
    private String codeArticle;
    private String designation;
    private BigDecimal prixUnitaireHt;
    private BigDecimal tauxTva;
    private BigDecimal prixUnitaireTTC;
    private String Photo;
    /** Quantite sous laquelle l'article est signale. Facultatif. */
    private BigDecimal seuilAlerte;
    /** Le prix d'achat HT declare, par unite de base : le cout tant qu'aucun achat n'est recu. */
    private BigDecimal prixAchatHt;
    private CategoryDto category;
    private Long idEntreprise;
    /** L'unite du stock. Absente a la modification, celle de l'article est gardee. */
    private UniteMesure uniteBase;
    /** Suivi par lot. Absent a la modification, la valeur de l'article est gardee. */
    private Boolean suiviLot;
    private com.jumpy.tech.gestionstock.gestiondestock.entities.TypeDate typeDate;
    /** Jours d'alerte avant la date ; nul, le reglage du magasin. */
    private Integer delaiAlertePeremption;
    /**
     * En lecture seulement, et seulement sur les routes du catalogue : ils se gerent sur
     * /articles/{id}/conditionnements et /articles/{id}/codes-barres. Nuls ailleurs — une ligne
     * de vente n'a pas a recharger tout le catalogue de l'article qu'elle cite.
     */
    private List<ConditionnementDto> conditionnements;
    private List<CodeBarresDto> codesBarres;

    public static ArticleDto fromEntity(Article art) {
        if (art == null) {
            return null;

        }
        return ArticleDto.builder()
                .codeArticle(art.getCodeArticle())
                .Id(art.getId())
                .designation(art.getDesignation())
                .Photo(art.getPhoto())
                .prixUnitaireHt(art.getPrixUnitaire())
                .tauxTva(art.getTauxTva())
                .prixUnitaireTTC(art.getPrixUnitTTC())
                .seuilAlerte(art.getSeuilAlerte())
                .prixAchatHt(art.getPrixAchatHt())
                .idEntreprise(art.getIdEntreprise())
                .uniteBase(art.getUniteBase())
                .suiviLot(art.isSuiviLot())
                .typeDate(art.getTypeDate())
                .delaiAlertePeremption(art.getDelaiAlertePeremption())
                .category(CategoryDto.fromEntity(art.getCategory()))
                .build();


    }

    public static Article toEntity(ArticleDto dto) {
        if (dto == null) {
            return null;
        }
        Article art = new Article();
        art.setId(dto.getId());
        art.setCodeArticle(dto.getCodeArticle());
        art.setCategory(CategoryDto.toEntity(dto.getCategory()));
        art.setDesignation(dto.getDesignation());
        art.setPhoto(dto.getPhoto());
        art.setPrixUnitaire(dto.getPrixUnitaireHt());
        art.setTauxTva(dto.getTauxTva());
        art.setPrixUnitTTC(dto.getPrixUnitaireTTC());
        art.setSeuilAlerte(dto.getSeuilAlerte());
        art.setPrixAchatHt(dto.getPrixAchatHt());
        art.setIdEntreprise(dto.getIdEntreprise());
        art.setUniteBase(dto.getUniteBase() == null ? UniteMesure.PIECE : dto.getUniteBase());
        art.setSuiviLot(Boolean.TRUE.equals(dto.getSuiviLot()));
        art.setTypeDate(dto.getTypeDate());
        art.setDelaiAlertePeremption(dto.getDelaiAlertePeremption());
        return art;
    }
}
