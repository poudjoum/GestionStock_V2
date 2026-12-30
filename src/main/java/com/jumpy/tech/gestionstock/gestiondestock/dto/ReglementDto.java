package com.jumpy.tech.gestionstock.gestiondestock.dto;

import com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Reglement;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

@Builder
@NoArgsConstructor
@AllArgsConstructor
@Data
public class ReglementDto {

    private Long id;
    private Long idFacture;
    private String numeroFacture;
    private Instant dateReglement;
    private BigDecimal montant;
    /** Le timbre remis en plus, en especes. Lu seulement : le serveur le calcule. */
    private BigDecimal timbre;
    private ModeReglement mode;
    private String reference;
    /** Le tiroir ou l'argent est entre ; nul hors session. Lu seulement, jamais pris d'une demande. */
    private Long idSessionCaisse;
    private Long idCaissier;

    public static ReglementDto fromEntity(Reglement reglement) {
        if (reglement == null) {
            return null;
        }
        return ReglementDto.builder()
                .id(reglement.getId())
                .idFacture(reglement.getFacture() == null ? null : reglement.getFacture().getId())
                .numeroFacture(reglement.getFacture() == null ? null : reglement.getFacture().getNumero())
                .dateReglement(reglement.getDateReglement())
                .montant(reglement.getMontant())
                .timbre(reglement.getTimbre())
                .mode(reglement.getMode())
                .reference(reglement.getReference())
                .idSessionCaisse(reglement.getSession() == null ? null : reglement.getSession().getId())
                .idCaissier(reglement.getIdCaissier())
                .build();
    }
}
