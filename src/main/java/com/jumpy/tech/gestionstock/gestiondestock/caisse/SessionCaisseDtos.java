package com.jumpy.tech.gestionstock.gestiondestock.caisse;

import com.jumpy.tech.gestionstock.gestiondestock.entities.LigneBilletage;
import com.jumpy.tech.gestionstock.gestiondestock.entities.SessionCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.entities.StatutSessionCaisse;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Ce qui entre et sort de l'API des sessions de caisse. */
public final class SessionCaisseDtos {

    private SessionCaisseDtos() {
    }

    /** Une coupure et le nombre de billets ou de pieces comptes. */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LigneBilletageDto {
        private BigDecimal coupure;
        private Integer quantite;

        public static LigneBilletageDto fromEntity(LigneBilletage ligne) {
            return new LigneBilletageDto(ligne.getCoupure(), ligne.getQuantite());
        }
    }

    /**
     * L'ouverture d'un tiroir : le fond, compte billet par billet.
     *
     * Le fond se deduit du billetage. Le donner aussi n'est utile que comme controle : s'il ne
     * correspond pas au billetage, l'un des deux est faux et l'ouverture est refusee. Sans
     * billetage, le fond seul suffit — un tiroir vide s'ouvre a zero.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OuvertureDto {
        private BigDecimal fond;
        private List<LigneBilletageDto> billetage;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SessionDto {
        private Long id;
        private Long idSite;
        private String nomSite;
        private Long idCaissier;
        private StatutSessionCaisse statut;
        private Instant ouverteLe;
        private BigDecimal fondOuverture;
        private List<LigneBilletageDto> billetageOuverture;
        private Instant clotureeLe;
        private Instant valideeLe;

        public static SessionDto fromEntity(SessionCaisse session, List<LigneBilletage> billetageOuverture) {
            return SessionDto.builder()
                    .id(session.getId())
                    .idSite(session.getSite() == null ? null : session.getSite().getId())
                    .nomSite(session.getSite() == null ? null : session.getSite().getNom())
                    .idCaissier(session.getIdCaissier())
                    .statut(session.getStatut())
                    .ouverteLe(session.getOuverteLe())
                    .fondOuverture(session.getFondOuverture())
                    .billetageOuverture(billetageOuverture.stream().map(LigneBilletageDto::fromEntity).toList())
                    .clotureeLe(session.getClotureeLe())
                    .valideeLe(session.getValideeLe())
                    .build();
        }
    }
}
