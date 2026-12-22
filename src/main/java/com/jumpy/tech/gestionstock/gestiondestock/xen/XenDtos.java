package com.jumpy.tech.gestionstock.gestiondestock.xen;

import com.jumpy.tech.gestionstock.gestiondestock.entities.FormuleAbonnement;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Ce que l'API dit de Xen. */
public final class XenDtos {

    private XenDtos() {
    }

    /** Ce que la caisse montre : le QR ({@code adresse}), le code a taper, et ou en est le paiement. */
    public record PaiementXenDto(Long id, UsageXen usage, Long idFacture, BigDecimal montant, String reference,
                                 String adresse, StatutPaiementXen statut, Instant expireLe, String numeroClient,
                                 String motif, Long idReglement) {
    }

    /** {@code disponible} : l'installation parle a Xen ; {@code actif} : ce commerce l'a active. */
    public record EtatXenDto(boolean disponible, boolean actif) {
    }

    public record NumeroXenDto(String numero) {
    }

    public record CompteXenDto(boolean disponible, String numeroGerant, BigDecimal solde,
                               List<MouvementXenDto> mouvements) {
    }

    /**
     * Un mouvement du compte. Pour une vente ou un remboursement, ce qu'il y a derriere : la facture, le
     * client, ce qu'il a paye et la commission de Xen.
     */
    public record MouvementXenDto(String type, String reference, Instant date, BigDecimal montant, Long idFacture,
                                  String numeroFacture, String numeroClient, BigDecimal paye, BigDecimal commission) {
    }

    /** Sans {@code numero} : un QR a scanner. Avec : la demande arrive dans l'application Xen de ce numero. */
    public record AbonnementXenDto(FormuleAbonnement formule, String numero) {
    }
}
