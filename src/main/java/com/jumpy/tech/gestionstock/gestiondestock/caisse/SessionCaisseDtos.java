package com.jumpy.tech.gestionstock.gestiondestock.caisse;

import com.jumpy.tech.gestionstock.gestiondestock.entities.DestinationVersement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.LigneBilletage;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Reglement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.MouvementCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.entities.SessionCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.entities.StatutSessionCaisse;
import com.jumpy.tech.gestionstock.gestiondestock.entities.TypeMouvementCaisse;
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

    /**
     * Un encaissement entre dans le tiroir du caissier, tel qu'il le voit pendant la journee :
     * pour retrouver une vente, pas pour faire ses comptes. La liste ne porte aucun total — la
     * cloture reste a l'aveugle.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class EncaissementDto {
        private Long id;
        private Instant date;
        private String numeroFacture;
        private String client;
        private ModeReglement mode;
        private BigDecimal montant;
        /** Remis en plus, en especes : il est aussi dans le tiroir. */
        private BigDecimal timbre;

        public static EncaissementDto fromEntity(Reglement r) {
            return EncaissementDto.builder()
                    .id(r.getId())
                    .date(r.getDateReglement())
                    .numeroFacture(r.getFacture() == null ? null : r.getFacture().getNumero())
                    .client(r.getFacture() == null || r.getFacture().getClient() == null ? null
                            : r.getFacture().getClient().getNom())
                    .mode(r.getMode())
                    .montant(r.getMontant())
                    .timbre(r.getTimbre())
                    .build();
        }
    }

    /**
     * Une sortie de caisse ou un versement.
     *
     * `id`, `date` et `idAuteur` ne sont que lus : la date est celle de l'enregistrement, l'auteur
     * celui qui est connecte.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MouvementDto {
        private Long id;
        private TypeMouvementCaisse type;
        /** ESPECES ou CHEQUE : seuls ces deux-la sont dans le tiroir. */
        private ModeReglement mode;
        private BigDecimal montant;
        /** Pour des cheques : combien sortent du tiroir. Un, si rien n'est dit. */
        private Integer nombreCheques;
        private String motif;
        private String categorie;
        private DestinationVersement destination;
        private String beneficiaire;
        private String reference;
        private Instant date;
        private Long idAuteur;

        public static MouvementDto fromEntity(MouvementCaisse m) {
            return MouvementDto.builder()
                    .id(m.getId())
                    .type(m.getType())
                    .mode(m.getMode())
                    .montant(m.getMontant())
                    .nombreCheques(m.getNombreCheques())
                    .motif(m.getMotif())
                    .categorie(m.getCategorie())
                    .destination(m.getDestination())
                    .beneficiaire(m.getBeneficiaire())
                    .reference(m.getReference())
                    .date(m.getDateMouvement())
                    .idAuteur(m.getIdAuteur())
                    .build();
        }
    }

    /**
     * Ce que le caissier compte en fermant son tiroir.
     *
     * Comme a l'ouverture, les especes se deduisent du billetage ; le montant seul suffit quand
     * on ne compte pas coupure par coupure.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ClotureDto {
        private BigDecimal especes;
        private List<LigneBilletageDto> billetage;
        private Integer chequesNombre;
        private BigDecimal chequesMontant;
        private String commentaire;
    }

    /** Ce que le gerant recompte en recevant l'argent, et ce qu'il en dit. */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ValidationDto {
        private BigDecimal especes;
        private List<LigneBilletageDto> billetage;
        private Integer chequesNombre;
        private BigDecimal chequesMontant;
        /** Obligatoire des qu'il y a un ecart : c'est l'explication qu'on relira. */
        private String observation;
    }

    /** Les reglages de caisse du commerce. */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ReglagesDto {
        private Boolean caisseObligatoire;
        private BigDecimal seuilEcart;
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
        private String nomCaissier;
        private StatutSessionCaisse statut;
        private Instant ouverteLe;
        private BigDecimal fondOuverture;
        private List<LigneBilletageDto> billetageOuverture;
        private Instant clotureeLe;
        private Instant valideeLe;
        private Long idValidateur;
        private String nomValidateur;
        /** Connus a la validation seulement. */
        private BigDecimal ecartEspeces;
        private BigDecimal ecartCheques;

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
                    .idValidateur(session.getIdValidateur())
                    .ecartEspeces(session.getEcartEspeces())
                    .ecartCheques(session.getEcartCheques())
                    .build();
        }
    }

    /**
     * Ce qu'un tiroir doit contenir d'un moyen de paiement, et ce qu'on y a trouve.
     *
     * Trois montants, deux personnes : le systeme dit ce qui est attendu, le caissier ce qu'il a
     * compte, le gerant ce qu'il a recu. L'ecart officiel est recu moins attendu ; l'ecart de
     * remise, recu moins declare, dit si un manque est apparu entre le tiroir et le gerant.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TiroirDto {
        private ModeReglement mode;
        /** Le fond d'ouverture ; zero pour les cheques. */
        private BigDecimal fond;
        private BigDecimal encaisse;
        private long nombreEncaissements;
        private BigDecimal sorties;
        private BigDecimal versements;
        private BigDecimal attendu;
        /** Le nombre de cheques attendus ; nul pour les especes. */
        private Integer nombreAttendu;

        private BigDecimal declare;
        private Integer nombreDeclare;
        private BigDecimal recu;
        private Integer nombreRecu;

        /** Declare moins attendu : ce que le caissier a trouve dans son tiroir. */
        private BigDecimal ecartCaissier;
        /** Recu moins attendu : l'ecart officiel, constate par le gerant. */
        private BigDecimal ecart;
        /** Recu moins declare : ce qui a change entre le tiroir et la remise au gerant. */
        private BigDecimal ecartRemise;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TotalParModeDto {
        private ModeReglement mode;
        private BigDecimal montant;
        private long nombre;
    }

    /**
     * Le rapport d'un tiroir : ce qui est entre, ce qui est sorti, ce qui devrait rester, ce
     * qu'on a trouve.
     *
     * `aveugle` : le caissier qui consulte son propre tiroir encore ouvert ne voit ni les
     * encaissements ni l'attendu. Il compterait sinon pour retrouver un chiffre, et l'ecart ne
     * voudrait plus rien dire.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RapportDto {
        private SessionDto session;
        private boolean aveugle;

        private TiroirDto especes;
        private TiroirDto cheques;
        /** Mobile money, virement, autre : ils ne sont pas dans le tiroir, on les rapproche d'un releve. */
        private List<TotalParModeDto> autres;
        /** Les bons d'achat recus : ils reglent des ventes, mais aucun argent n'entre. */
        private TotalParModeDto bonsAchat;
        /** Tout ce qui est entre, hors bons d'achat. */
        private BigDecimal totalEncaisse;

        private List<MouvementDto> mouvements;
        private List<LigneBilletageDto> billetageCloture;
        private List<LigneBilletageDto> billetageReception;
        private String commentaireCloture;
        private String observationValidation;

        /**
         * Ce qui est arrive dans le tiroir apres sa validation : une vente faite hors ligne,
         * synchronisee plus tard. Le rapport valide ne bouge pas ; cet argent est montre a part.
         */
        private BigDecimal encaisseApresValidation;
        private long nombreApresValidation;
    }

    /**
     * Le rapport journalier : les tiroirs d'une journee, et leur somme.
     *
     * `totalEspeces` et `totalCheques` additionnent les tiroirs : l'attendu de tous, le declare
     * de ceux qui sont clotures, le recu et l'ecart de ceux qui sont valides. `horsSession` : ce
     * qui est entre ce jour-la sans tiroir — le bureau, ou un caissier sans caisse ouverte.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class JournalDto {
        private java.time.LocalDate jour;
        /** Nul quand le journal couvre tous les magasins. */
        private Long idSite;
        private String nomSite;
        private List<RapportDto> sessions;
        private TiroirDto totalEspeces;
        private TiroirDto totalCheques;
        private List<TotalParModeDto> autres;
        private TotalParModeDto bonsAchat;
        private List<TotalParModeDto> horsSession;
        /** Tout ce qui est entre dans la journee, tiroirs et hors tiroirs, hors bons d'achat. */
        private BigDecimal totalEncaisse;
        private int nombreSessions;
        /** Ceux qui ne sont pas encore valides : le journal n'est definitif qu'a zero. */
        private int nombreNonValidees;
    }
}
