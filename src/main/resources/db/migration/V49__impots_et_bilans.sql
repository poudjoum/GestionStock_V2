-- Les impots a declarer et le bilan de gestion : une option, fermee par defaut, comme la paie.
alter table entreprise add column fiscalite_active boolean not null default false;

-- Ce que la loi demande de savoir du commerce. `depuis` : le premier mois suivi ; ce qui precede se
-- resume en trois montants, faute de quoi un commerce qui adopte l'outil en juin paraitrait neuf.
create table reglages_fiscaux (
    id                   bigserial primary key,
    id_entreprise        bigint not null references entreprise (id),
    regime               varchar(4) not null,
    activite             varchar(10) not null,
    centre               varchar(10) not null,
    societe              boolean not null,
    adherent_cga         boolean not null,
    igs_trimestriel      boolean not null,
    salaires_mensuels    boolean not null,
    depuis               date not null,
    credit_tva           numeric(19, 0) not null default 0,
    ventes_avant         numeric(19, 0) not null default 0,
    ventes_annee_precedente numeric(19, 0),
    creation_date        timestamp(6) with time zone not null,
    last_modified_date   timestamp(6) with time zone,
    constraint ux_reglages_fiscaux unique (id_entreprise),
    constraint ck_reglages_fiscaux_regime check (regime in ('IGS', 'REEL')),
    constraint ck_reglages_fiscaux_activite check (activite in ('COMMERCE', 'LIBERALE')),
    constraint ck_reglages_fiscaux_centre check (centre in ('GRANDES', 'MOYENNES', 'LOCAL')),
    constraint ck_reglages_fiscaux_depuis check (extract(day from depuis) = 1),
    constraint ck_reglages_fiscaux_montants check (credit_tva >= 0 and ventes_avant >= 0
        and (ventes_annee_precedente is null or ventes_annee_precedente >= 0))
);

-- Ce que le commerce paie hors du tiroir-caisse : le loyer, la banque, une facture par virement.
create table depense (
    id                   bigserial primary key,
    id_entreprise        bigint not null references entreprise (id),
    jour                 date not null,
    categorie            varchar(20) not null,
    libelle              varchar(200) not null,
    fournisseur          varchar(150),
    niu_fournisseur      varchar(30),
    montant_ttc          numeric(19, 0) not null,
    montant_tva          numeric(19, 0) not null default 0,
    moyen                varchar(20) not null,
    reference            varchar(100),
    facture_electronique boolean not null default false,
    -- Ce que la loi laisse deduire de `montant_tva`, et le mois ou cela se deduit : une facture
    -- retrouvee apres la declaration de son mois se deduit au mois suivant.
    tva_deductible       numeric(19, 0) not null default 0,
    mois_tva             date not null,
    creation_date        timestamp(6) with time zone not null,
    last_modified_date   timestamp(6) with time zone,
    constraint ck_depense_montants check (montant_ttc > 0 and montant_tva >= 0 and montant_tva < montant_ttc
        and tva_deductible >= 0 and tva_deductible <= montant_tva),
    constraint ck_depense_mois_tva check (extract(day from mois_tva) = 1)
);
create index ix_depense_entreprise on depense (id_entreprise, jour);

-- Une declaration notee faite : ses montants ne bougent plus, meme si une facture est annulee apres.
create table declaration_fiscale (
    id                   bigserial primary key,
    id_entreprise        bigint not null references entreprise (id),
    type                 varchar(20) not null,
    debut                date not null,
    fin                  date not null,
    montant              numeric(19, 0),
    credit_reporte       numeric(19, 0) not null default 0,
    faite_le             date not null,
    reference            varchar(100),
    faite_par            varchar(100),
    creation_date        timestamp(6) with time zone not null,
    last_modified_date   timestamp(6) with time zone,
    constraint ux_declaration_fiscale unique (id_entreprise, type, debut),
    constraint ck_declaration_fiscale_dates check (fin > debut)
);
create table declaration_ligne (
    id_declaration       bigint not null references declaration_fiscale (id) on delete cascade,
    ordre                integer not null,
    libelle              varchar(150) not null,
    montant              numeric(19, 0),
    primary key (id_declaration, ordre)
);
