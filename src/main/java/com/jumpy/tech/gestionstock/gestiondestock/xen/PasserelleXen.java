package com.jumpy.tech.gestionstock.gestiondestock.xen;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Ce que GestionStock demande a Xen. Tous les gestes sont rejouables : une reponse perdue se
 * retrouve en renvoyant la meme demande, l'argent ne bouge pas deux fois.
 */
public interface PasserelleXen {

    /** Faux : Xen n'est pas configure sur cette installation, rien n'en est montre. */
    boolean active();

    /** L'adresse que porte le QR : l'application Xen la reconnait, un navigateur y lit la marche a suivre. */
    String adresseAPayer(String reference);

    /** Demande un paiement. Sans {@code numeroClient}, elle est ouverte : paie qui scanne le QR. */
    Etat demander(Demande demande);

    Etat lire(String reference);

    /** Encaisse tout le montant bloque, au profit du commerce. */
    Etat encaisser(String reference, BigDecimal montant);

    /** Retire la demande ; si le client avait accepte, tout lui est rendu. */
    Etat annuler(String reference);

    /** Rend de l'argent a un client depuis le compte du commerce ; rend la reference du versement. */
    String rembourser(String cle, String commerce, String numeroClient, BigDecimal montant, String description);

    /** Declare le commerce, ou change son nom et le numero de son gerant. */
    Compte declarer(String commerce, String nom, String numeroGerant);

    Compte releve(String commerce, int limite);

    record Demande(String cle, String commerce, String commande, String description, String numeroClient,
                   BigDecimal montant) {
    }

    /** {@code statut} : celui de Xen (AWAITING_AUTHORIZATION, HELD, CAPTURED...). */
    record Etat(String reference, String statut, String numeroClient, Instant expireLe, BigDecimal bloque) {
    }

    record Mouvement(String type, String reference, Instant date, BigDecimal montant) {
    }

    record Compte(String nom, String numeroGerant, BigDecimal solde, List<Mouvement> mouvements) {
    }

    /** Xen a refuse ({@code refus}), ou n'a pas repondu : dans ce second cas, on reessaie. */
    class XenException extends RuntimeException {
        private final boolean refus;

        public XenException(String message, boolean refus) {
            super(message);
            this.refus = refus;
        }

        public boolean refus() {
            return refus;
        }
    }
}
