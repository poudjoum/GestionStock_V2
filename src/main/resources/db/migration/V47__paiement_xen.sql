-- Xen, le portefeuille commun des applications, devient un moyen de paiement (decisions du 22/12/2026).
--
-- Au comptoir, la caisse montre un QR : le client le scanne avec son application Xen et paie. Le
-- gerant paie son abonnement de la meme facon. Xen fait foi : le reglement ne s'ecrit ici qu'une
-- fois l'argent arrive sur le compte Xen du commerce.
alter table reglement drop constraint ck_reglement_mode;
alter table reglement add constraint ck_reglement_mode check (mode in
    ('ESPECES', 'MOBILE_MONEY', 'VIREMENT', 'CHEQUE', 'BON_ACHAT', 'XEN', 'AUTRE'));

alter table paiement_abonnement drop constraint ck_paiement_abonnement_moyen;
alter table paiement_abonnement add constraint ck_paiement_abonnement_moyen check (moyen in
    ('MOBILE_MONEY', 'VIREMENT', 'ESPECES', 'CARTE', 'XEN', 'AUTRE'));

-- Le numero Xen du gerant, qui verra le compte du commerce dans son application et pourra en
-- retirer l'argent. Vide : le commerce n'encaisse pas avec Xen.
alter table entreprise add column xen_numero_gerant varchar(20);
-- De meme pour l'editeur, qui encaisse les abonnements.
alter table reglages_plateforme add column xen_numero_editeur varchar(20);

create table paiement_xen (
    id                     bigserial primary key,
    id_entreprise          bigint not null references entreprise (id),
    usage                  varchar(12) not null,
    -- Ce que le paiement regle : une facture, ou une periode d'abonnement.
    id_facture             bigint references facture (id),
    formule                varchar(10),
    -- Xen compte en francs entiers ; la facture peut porter des centimes. `montant` est ce que le
    -- client paie, `montant_regle` ce que la facture en retient.
    montant                numeric(19, 0) not null,
    montant_regle          numeric(19, 2) not null,
    -- Notre cle, tiree avant l'appel : renvoyer la meme demande n'en cree pas une seconde.
    cle                    varchar(64) not null,
    -- La reference de Xen (MP-...), vide tant qu'il n'a pas repondu.
    reference              varchar(20),
    statut                 varchar(12) not null,
    expire_le              timestamp(6) with time zone,
    numero_client          varchar(20),
    motif                  varchar(300),
    -- Le caissier et son tiroir au moment de la demande : le reglement s'ecrit parfois plus tard,
    -- sans personne de connecte.
    id_caissier            bigint,
    id_session_caisse      bigint references session_caisse (id),
    demande_par            varchar(100),
    id_reglement           bigint,
    id_paiement_abonnement bigint references paiement_abonnement (id),
    reference_remboursement varchar(40),
    creation_date          timestamp(6) with time zone not null,
    last_modified_date     timestamp(6) with time zone,
    constraint ux_paiement_xen_cle unique (cle),
    constraint ux_paiement_xen_reference unique (reference),
    constraint ck_paiement_xen_usage check ((usage = 'VENTE' and id_facture is not null)
        or (usage = 'ABONNEMENT' and formule in ('MENSUELLE', 'ANNUELLE'))),
    constraint ck_paiement_xen_statut check (statut in
        ('EN_ATTENTE', 'PAYE', 'ANNULE', 'EXPIRE', 'REFUSE', 'ECHOUE', 'REMBOURSE')),
    constraint ck_paiement_xen_montant check (montant > 0 and montant_regle > 0)
);

-- Un seul QR valable a la fois pour une facture, et pour l'abonnement d'un commerce : deux QR payes
-- feraient payer deux fois.
create unique index ux_paiement_xen_facture on paiement_xen (id_facture) where statut = 'EN_ATTENTE' and usage = 'VENTE';
create unique index ux_paiement_xen_abonnement on paiement_xen (id_entreprise) where statut = 'EN_ATTENTE' and usage = 'ABONNEMENT';
create index ix_paiement_xen_attente on paiement_xen (creation_date) where statut = 'EN_ATTENTE';
