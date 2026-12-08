package com.jumpy.tech.gestionstock.gestiondestock.dto;

import com.jumpy.tech.gestionstock.gestiondestock.entities.CommandeFour;
import com.jumpy.tech.gestionstock.gestiondestock.entities.EtatCommande;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

@Builder
@NoArgsConstructor
@AllArgsConstructor
@Data

public class CommandeFourDto {

    private Long id;
    private String code;

    private Instant dateCommande;

    private FournisseurDto fournisseur;
    private Long idEntreprise;
    private EtatCommande etat;
    /** Le site ou elle sera livree. A la creation, facultatif : le site actif. */
    private Long idSite;
    private String nomSite;
    /** Renseigne quand la commande a ete cloturee sans avoir tout recu. */
    private String motifCloture;

    private List<LigneCmndeFournisseurDto> ligneCmndeFournisseur;

    public static CommandeFourDto fromEntity(CommandeFour cmdeF) {
        if(cmdeF==null) {
            return null;
        }
        return CommandeFourDto.builder()
                .id(cmdeF.getId())
                .code(cmdeF.getCode())
                .dateCommande(cmdeF.getDateCommande())
                .fournisseur(FournisseurDto.fromEntity(cmdeF.getFournisseur()))
                .idSite(cmdeF.getSite() == null ? null : cmdeF.getSite().getId())
                .nomSite(cmdeF.getSite() == null ? null : cmdeF.getSite().getNom())
                .idEntreprise(cmdeF.getIdEntreprise())
                .etat(cmdeF.getEtat())
                .motifCloture(cmdeF.getMotifCloture())
                .build();
    }
    public static CommandeFour toEntity(CommandeFourDto dto) {
        if(dto==null) {
            return null;
        }
        CommandeFour cf=new CommandeFour();
        cf.setId(dto.getId());
        cf.setCode(dto.getCode());
        cf.setDateCommande(dto.getDateCommande());
        cf.setFournisseur(FournisseurDto.toEntity(dto.getFournisseur()));
        cf.setIdEntreprise(dto.getIdEntreprise());
        cf.setEtat(dto.getEtat());
        cf.setMotifCloture(dto.getMotifCloture());
        return cf;
    }
}
