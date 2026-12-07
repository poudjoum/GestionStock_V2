-- Les sessions de caisse : le tiroir d'un caissier, de son ouverture a la validation du gerant.
--
-- Jusqu'ici, la caisse se lisait par magasin et par jour : on savait ce qui etait entre, pas dans
-- quel tiroir. Impossible alors de dire a un caissier qu'il lui manque deux mille francs.
--
-- Le cycle : le caissier ouvre avec un fond compte billet par billet ; il encaisse, sort de
-- l'argent pour une depense justifiee, verse au coffre ou a la banque ; il cloture en comptant son
-- tiroir ; le gerant recompte ce qu'il recoit et valide. L'ecart officiel est celui du gerant :
-- l'argent recu, moins ce que le systeme attendait.

create table session_caisse (
    id                        bigserial primary key,
    id_entreprise             bigint not null references entreprise (id),
    id_site                   bigint not null references site (id),
    id_caissier               bigint not null,
    statut                    varchar(10) not null,
    ouverte_le                timestamp(6) with time zone not null,
    -- Le fond de caisse, total du billetage d'ouverture.
    fond_ouverture            numeric(19, 2) not null,

    -- La cloture du caissier : ce qu'il dit avoir dans son tiroir.
    cloturee_le               timestamp(6) with time zone,
    especes_declarees         numeric(19, 2),
    cheques_declares_nombre   integer,
    cheques_declares_montant  numeric(19, 2),
    commentaire_cloture       varchar(1000),

    -- Ce que le systeme attendait, fige a la validation : le rapport valide ne bouge plus, meme si
    -- une vente hors ligne arrive ensuite.
    especes_attendues         numeric(19, 2),
    cheques_attendus_nombre   integer,
    cheques_attendus_montant  numeric(19, 2),

    -- La validation du gerant : ce qu'il a recu, et l'ecart qui en resulte.
    validee_le                timestamp(6) with time zone,
    id_validateur             bigint,
    especes_recues            numeric(19, 2),
    cheques_recus_nombre      integer,
    cheques_recus_montant     numeric(19, 2),
    ecart_especes             numeric(19, 2),
    ecart_cheques             numeric(19, 2),
    observation_validation    varchar(1000),

    creation_date             timestamp(6) with time zone not null,
    last_modified_date        timestamp(6) with time zone,

    constraint ck_session_caisse_statut check (statut in ('OUVERTE', 'CLOTUREE', 'VALIDEE')),
    constraint ck_session_caisse_fond check (fond_ouverture >= 0),
    constraint ck_session_caisse_cloture check (statut = 'OUVERTE' or (cloturee_le is not null
        and especes_declarees is not null)),
    constraint ck_session_caisse_validation check (statut <> 'VALIDEE' or (validee_le is not null
        and id_validateur is not null and especes_recues is not null and ecart_especes is not null)),
    -- Personne ne valide son propre tiroir.
    constraint ck_session_caisse_validateur check (id_validateur is null or id_validateur <> id_caissier)
);

-- Un caissier n'a qu'un tiroir ouvert a la fois : c'est ce qui permet de rattacher sans ambiguite
-- un encaissement a sa session.
create unique index ux_session_caisse_ouverte on session_caisse (id_caissier) where statut = 'OUVERTE';
create index ix_session_caisse_site on session_caisse (id_site, ouverte_le desc);
create index ix_session_caisse_entreprise on session_caisse (id_entreprise, statut);

-- Le billetage : combien de chaque coupure, a l'ouverture, a la cloture du caissier et a la
-- reception par le gerant. Le total se calcule a partir des lignes, il ne se saisit jamais.
create table ligne_billetage (
    id                  bigserial primary key,
    id_session_caisse   bigint not null references session_caisse (id),
    moment              varchar(10) not null,
    coupure             numeric(19, 2) not null,
    quantite            integer not null,
    creation_date       timestamp(6) with time zone not null,
    last_modified_date  timestamp(6) with time zone,
    constraint ck_ligne_billetage_moment check (moment in ('OUVERTURE', 'CLOTURE', 'RECEPTION')),
    constraint ck_ligne_billetage_coupure check (coupure > 0),
    constraint ck_ligne_billetage_quantite check (quantite >= 0),
    constraint ux_ligne_billetage unique (id_session_caisse, moment, coupure)
);

-- L'argent qui sort du tiroir autrement que pour rendre la monnaie : une depense justifiee, ou un
-- versement a la banque, au coffre, au gerant.
create table mouvement_caisse (
    id                  bigserial primary key,
    id_session_caisse   bigint not null references session_caisse (id),
    id_entreprise       bigint not null references entreprise (id),
    type                varchar(10) not null,
    mode                varchar(20) not null,
    montant             numeric(19, 2) not null,
    date_mouvement      timestamp(6) with time zone not null,
    motif               varchar(500) not null,
    -- Pour une sortie : la nature de la depense (transport, fournitures, ...).
    categorie           varchar(50),
    -- Pour un versement : ou part l'argent.
    destination         varchar(10),
    beneficiaire        varchar(255),
    -- Le numero de la piece justificative, du bordereau de banque, du cheque.
    reference           varchar(100),
    id_auteur           bigint,
    creation_date       timestamp(6) with time zone not null,
    last_modified_date  timestamp(6) with time zone,
    constraint ck_mouvement_caisse_type check (type in ('SORTIE', 'VERSEMENT')),
    constraint ck_mouvement_caisse_mode check (mode in ('ESPECES', 'CHEQUE')),
    constraint ck_mouvement_caisse_montant check (montant > 0),
    constraint ck_mouvement_caisse_destination check (destination is null
        or destination in ('BANQUE', 'COFFRE', 'GERANT', 'AUTRE')),
    constraint ck_mouvement_caisse_versement check (type <> 'VERSEMENT' or destination is not null)
);

create index ix_mouvement_caisse_session on mouvement_caisse (id_session_caisse);

-- Chaque encaissement dit desormais qui l'a recu, et dans quel tiroir. Les anciens restent sans
-- session : ils se lisent toujours dans l'etat par magasin.
alter table reglement add column id_session_caisse bigint references session_caisse (id);
alter table reglement add column id_caissier bigint;
create index ix_reglement_session_caisse on reglement (id_session_caisse);
