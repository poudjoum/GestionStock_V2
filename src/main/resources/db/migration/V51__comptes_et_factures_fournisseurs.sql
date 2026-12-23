-- Ou est l'argent du commerce : sa caisse, sa banque, son Mobile Money.
-- Le solde n'est tenu a jour nulle part : il se somme a la lecture, depuis le matin de `depuis`.
create table compte_tresorerie (
    id                   bigserial primary key,
    id_entreprise        bigint not null references entreprise (id),
    nom                  varchar(80) not null,
    type                 varchar(15) not null,
    numero               varchar(60),
    solde_depart         numeric(19, 0) not null,
    depuis               date not null,
    ferme                boolean not null default false,
    creation_date        timestamp(6) with time zone not null,
    last_modified_date   timestamp(6) with time zone,
    constraint ck_compte_tresorerie_type check (type in ('CAISSE', 'BANQUE', 'MOBILE_MONEY', 'XEN', 'AUTRE'))
);
create index ix_compte_tresorerie_entreprise on compte_tresorerie (id_entreprise);

-- Le compte ou tombe l'argent recu ou paye par un moyen, a partir d'un jour. Changer de compte
-- ajoute une ligne : ce qui precede reste sur l'ancien. Sans compte : le moyen n'est plus suivi.
create table affectation_moyen (
    id                   bigserial primary key,
    id_entreprise        bigint not null references entreprise (id),
    moyen                varchar(20) not null,
    id_compte            bigint references compte_tresorerie (id),
    depuis               date not null,
    creation_date        timestamp(6) with time zone not null,
    last_modified_date   timestamp(6) with time zone,
    constraint ux_affectation_moyen unique (id_entreprise, moyen, depuis)
);

-- L'argent qui bouge sans vente ni achat : d'un compte a l'autre, du proprietaire, vers l'Etat.
create table operation_compte (
    id                   bigserial primary key,
    id_entreprise        bigint not null references entreprise (id),
    type                 varchar(12) not null,
    jour                 date not null,
    id_compte            bigint not null references compte_tresorerie (id),
    id_compte_destination bigint references compte_tresorerie (id),
    montant              numeric(19, 0) not null,
    motif                varchar(200),
    reference            varchar(100),
    note_par             varchar(100),
    -- Un versement a l'Etat de ce qui a ete retenu a des fournisseurs, pour les paiements d'un mois.
    retenue              varchar(10),
    mois_retenue         date,
    creation_date        timestamp(6) with time zone not null,
    last_modified_date   timestamp(6) with time zone,
    constraint ck_operation_compte_retenue check ((retenue is null) = (mois_retenue is null)
        and (retenue is null or (type = 'ETAT' and retenue in ('LOYER', 'HONORAIRES') and extract(day from mois_retenue) = 1))),
    constraint ck_operation_compte_type check (type in ('TRANSFERT', 'APPORT', 'RETRAIT', 'ETAT', 'AJUSTEMENT')),
    -- Seul un ajustement peut retirer : le sens des autres se lit dans leur type.
    constraint ck_operation_compte_montant check (montant <> 0 and (montant > 0 or type = 'AJUSTEMENT')),
    constraint ck_operation_compte_destination check ((type = 'TRANSFERT') = (id_compte_destination is not null)
        and id_compte_destination is distinct from id_compte)
);
create index ix_operation_compte_entreprise on operation_compte (id_entreprise, jour);

-- Ce que le commerce doit a un fournisseur.
create table facture_fournisseur (
    id                   bigserial primary key,
    id_entreprise        bigint not null references entreprise (id),
    id_fournisseur       bigint not null references fournisseur (id),
    id_commande          bigint references commande_fournisseur (id),
    -- La part de la commande que cette facture couvre, au prix commande. Le reste recu est encore a
    -- facturer ; le montant de la facture, lui, peut differer : remise, transport.
    valeur_couverte      numeric(19, 0) not null default 0,
    numero               varchar(60),
    jour                 date not null,
    echeance             date,
    categorie            varchar(20) not null,
    libelle              varchar(200) not null,
    -- Tout ce que la facture demande, taxe et precompte compris.
    montant_ttc          numeric(19, 0) not null,
    montant_tva          numeric(19, 0) not null default 0,
    -- Le precompte sur achats (article 21) : une avance sur l'impot du commerce, pas un cout.
    precompte            numeric(19, 0) not null default 0,
    niu_fournisseur      varchar(30),
    facture_electronique boolean not null default false,
    -- Ce que la loi fait garder sur le paiement, pour le verser aux impots a la place du fournisseur :
    -- 10 % des loyers (article 87), 5,5 % des honoraires (article 92 bis).
    retenue              varchar(10) not null,
    montant_retenue      numeric(19, 0) not null default 0,
    -- Payee avant le suivi des comptes : aucun solde n'en porte la trace.
    deja_payee           boolean not null default false,
    creation_date        timestamp(6) with time zone not null,
    last_modified_date   timestamp(6) with time zone,
    constraint ck_facture_fournisseur_montant check (montant_ttc > 0 and valeur_couverte >= 0
        and montant_tva >= 0 and precompte >= 0 and montant_tva + precompte < montant_ttc),
    constraint ck_facture_fournisseur_retenue check (retenue in ('AUCUNE', 'LOYER', 'HONORAIRES') and montant_retenue >= 0
        and montant_retenue < montant_ttc and (retenue <> 'AUCUNE' or montant_retenue = 0)),
    constraint ck_facture_fournisseur_echeance check (echeance is null or echeance >= jour)
);
create index ix_facture_fournisseur_entreprise on facture_fournisseur (id_entreprise, jour);
create index ix_facture_fournisseur_commande on facture_fournisseur (id_commande);
create unique index ux_facture_fournisseur_numero on facture_fournisseur (id_fournisseur, lower(numero)) where numero is not null;

create table reglement_fournisseur (
    id                   bigserial primary key,
    id_entreprise        bigint not null references entreprise (id),
    id_facture           bigint not null references facture_fournisseur (id),
    id_compte            bigint not null references compte_tresorerie (id),
    jour                 date not null,
    montant              numeric(19, 0) not null check (montant > 0),
    moyen                varchar(20) not null,
    reference            varchar(100),
    -- Pris dans un tiroir ouvert : la sortie du tiroir et ce paiement sont le meme argent.
    id_mouvement_caisse  bigint references mouvement_caisse (id),
    note_par             varchar(100),
    creation_date        timestamp(6) with time zone not null,
    last_modified_date   timestamp(6) with time zone
);
create index ix_reglement_fournisseur_facture on reglement_fournisseur (id_facture);
create index ix_reglement_fournisseur_entreprise on reglement_fournisseur (id_entreprise, jour);
create unique index ux_reglement_fournisseur_mouvement on reglement_fournisseur (id_mouvement_caisse) where id_mouvement_caisse is not null;

-- Le bilan et la TVA lisent les depenses : une facture fournisseur y a la sienne, qui la suit. Elle
-- n'a pas de moyen de paiement tant que rien n'est paye.
alter table depense alter column moyen drop not null;
alter table depense add column id_compte bigint references compte_tresorerie (id);
alter table depense add column id_facture_fournisseur bigint references facture_fournisseur (id);
-- Le jour ou la TVA de la facture devient recuperable : la livraison pour un bien, le paiement pour un
-- service (article 134). Nul : pas encore. Ne sert qu'aux depenses nees d'une facture.
alter table depense add column jour_tva date;
create unique index ux_depense_facture_fournisseur on depense (id_facture_fournisseur) where id_facture_fournisseur is not null;
