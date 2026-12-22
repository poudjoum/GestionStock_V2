-- Les ressources humaines et la paie, selon les regles camerounaises (decisions du 22/12/2026).
--
-- Une option, fermee par defaut : l'editeur l'ouvre commerce par commerce. Le gerant tient les
-- dossiers, les conges et les absences ; les salaires, les avances et les bulletins ne se lisent que
-- de l'administrateur et du comptable. C'est pourquoi la remuneration a sa propre table : le dossier
-- d'un employe se lit sans jamais croiser un montant.
alter table entreprise add column rh_paie_active boolean not null default false;

-- Ce qui depend du commerce : son immatriculation et ses taux a la CNPS, ses usages.
create table reglages_paie (
    id                    bigserial primary key,
    id_entreprise         bigint not null references entreprise (id),
    numero_employeur      varchar(30),
    regime_cnps           varchar(12) not null,
    groupe_risque         char(1) not null,
    -- 1,5 jour ouvrable par mois de service : le minimum legal. Une convention peut donner plus.
    jours_conge_par_mois  numeric(4, 2) not null,
    prime_anciennete      boolean not null,
    creation_date         timestamp(6) with time zone not null,
    last_modified_date    timestamp(6) with time zone,
    constraint ux_reglages_paie unique (id_entreprise),
    constraint ck_reglages_paie_regime check (regime_cnps in ('GENERAL', 'AGRICOLE', 'ENSEIGNEMENT')),
    constraint ck_reglages_paie_groupe check (groupe_risque in ('A', 'B', 'C')),
    constraint ck_reglages_paie_conge check (jours_conge_par_mois between 1.5 and 5)
);

-- Les taux de la loi, dates : une loi de finances change le bareme, pas les bulletins deja etablis.
-- Tenus par l'editeur pour tous. Tant qu'aucun n'est en vigueur, le bareme du code s'applique.
create table bareme_paie (
    id                  bigserial primary key,
    effet_le            date not null,
    note                varchar(300),
    contenu             text not null,
    creation_date       timestamp(6) with time zone not null,
    last_modified_date  timestamp(6) with time zone,
    constraint ux_bareme_paie unique (effet_le)
);

create table employe (
    id                   bigserial primary key,
    id_entreprise        bigint not null references entreprise (id),
    id_site              bigint references site (id),
    matricule            varchar(20) not null,
    nom                  varchar(100) not null,
    prenoms              varchar(100),
    sexe                 char(1) not null,
    date_naissance       date,
    lieu_naissance       varchar(100),
    numero_cni           varchar(30),
    numero_cnps          varchar(30),
    niu                  varchar(30),
    telephone            varchar(30),
    email                varchar(150),
    adresse              varchar(255),
    situation            varchar(12),
    contact_urgence      varchar(200),
    embauche             date not null,
    sortie               date,
    motif_sortie         varchar(20),
    -- Un commerce qui adopte l'outil a deja des employes : le solde de conges qu'ils avaient ce
    -- jour-la. Sans reprise, tout se compte depuis l'embauche.
    conges_reprise       numeric(6, 2),
    conges_reprise_le    date,
    -- Les dispenses du Code general des impots. La carte d'invalidite (article 124 quater) vaut jusqu'a
    -- sa date ; le premier emploi d'un jeune diplome (article 105), trois ans depuis la signature.
    carte_invalidite_au  date,
    premier_emploi_le    date,
    creation_date        timestamp(6) with time zone not null,
    last_modified_date   timestamp(6) with time zone,
    constraint ux_employe_matricule unique (id_entreprise, matricule),
    constraint ck_employe_sexe check (sexe in ('F', 'M')),
    constraint ck_employe_sortie check (sortie is null or sortie >= embauche),
    constraint ck_employe_motif check ((sortie is null) = (motif_sortie is null)),
    constraint ck_employe_reprise check ((conges_reprise is null) = (conges_reprise_le is null))
);
create index ix_employe_entreprise on employe (id_entreprise, nom);

-- Les naissances des enfants : une mere a deux jours de conge de plus par enfant de moins de six ans.
create table employe_enfant (
    id_employe  bigint not null references employe (id) on delete cascade,
    naissance   date not null
);
create index ix_employe_enfant on employe_enfant (id_employe);

create table contrat_employe (
    id                   bigserial primary key,
    id_employe           bigint not null references employe (id),
    type                 varchar(12) not null,
    debut                date not null,
    fin                  date,
    fin_essai            date,
    poste                varchar(100) not null,
    categorie            varchar(10),
    echelon              varchar(5),
    heures_hebdo         numeric(4, 1) not null,
    creation_date        timestamp(6) with time zone not null,
    last_modified_date   timestamp(6) with time zone,
    constraint ux_contrat_employe unique (id_employe, debut),
    constraint ck_contrat_employe_type check (type in ('CDI', 'CDD', 'TEMPORAIRE', 'STAGE')),
    constraint ck_contrat_employe_fin check ((type = 'CDI' and fin is null) or (type <> 'CDI' and fin >= debut)),
    constraint ck_contrat_employe_heures check (heures_hebdo > 0 and heures_hebdo <= 60)
);

create table conge_employe (
    id                   bigserial primary key,
    id_employe           bigint not null references employe (id),
    type                 varchar(16) not null,
    debut                date not null,
    fin                  date not null,
    -- En jours ouvrables, du lundi au samedi hors jours feries ; corrigeable a la saisie, les fetes
    -- musulmanes n'etant connues que quelques jours avant.
    jours                numeric(5, 1) not null,
    paye                 boolean not null,
    motif                varchar(300),
    annule               boolean not null default false,
    creation_date        timestamp(6) with time zone not null,
    last_modified_date   timestamp(6) with time zone,
    constraint ck_conge_employe_type check (type in
        ('ANNUEL', 'MATERNITE', 'MALADIE', 'ACCIDENT', 'PERMISSION', 'SANS_SOLDE', 'INJUSTIFIEE')),
    constraint ck_conge_employe_dates check (fin >= debut),
    constraint ck_conge_employe_jours check (jours >= 0)
);
create index ix_conge_employe on conge_employe (id_employe, debut);

-- Ce que gagne un employe a partir d'un mois. On n'ecrase pas : une augmentation est une ligne de plus.
create table remuneration (
    id                   bigserial primary key,
    id_employe           bigint not null references employe (id),
    effet_le             date not null,
    salaire_base         numeric(19, 0) not null,
    -- Le remboursement des frais de transport : ni impose ni cotise.
    transport            numeric(19, 0) not null,
    logement             boolean not null,
    electricite          boolean not null,
    eau                  boolean not null,
    nourriture           boolean not null,
    domestiques          integer not null,
    vehicules            integer not null,
    telephone            boolean not null,
    carburant            boolean not null,
    gardiennage          boolean not null,
    internet             boolean not null,
    creation_date        timestamp(6) with time zone not null,
    last_modified_date   timestamp(6) with time zone,
    constraint ux_remuneration unique (id_employe, effet_le),
    constraint ck_remuneration_mois check (extract(day from effet_le) = 1),
    constraint ck_remuneration_montants check (salaire_base > 0 and transport >= 0
        and domestiques between 0 and 9 and vehicules between 0 and 9)
);
create table remuneration_prime (
    id_remuneration      bigint not null references remuneration (id) on delete cascade,
    libelle              varchar(80) not null,
    montant              numeric(19, 0) not null check (montant > 0),
    imposable            boolean not null,
    -- Une prime attachee a la nature du travail entre dans le taux des heures supplementaires.
    liee_au_travail      boolean not null
);
create index ix_remuneration_prime on remuneration_prime (id_remuneration);

create table avance_salaire (
    id                   bigserial primary key,
    id_employe           bigint not null references employe (id),
    -- ACOMPTE : sur le mois en cours, repris en entier. AVANCE : rendue par retenues successives,
    -- dans la limite de la part du salaire que la loi laisse saisir (decret 94/197).
    type                 varchar(8) not null,
    versee_le            date not null,
    montant              numeric(19, 0) not null,
    mensualite           numeric(19, 0) not null,
    moyen                varchar(20) not null,
    motif                varchar(300),
    annulee              boolean not null default false,
    creation_date        timestamp(6) with time zone not null,
    last_modified_date   timestamp(6) with time zone,
    constraint ck_avance_salaire_type check (type in ('ACOMPTE', 'AVANCE')),
    constraint ck_avance_salaire_montant check (montant > 0 and mensualite > 0 and mensualite <= montant)
);
create index ix_avance_salaire on avance_salaire (id_employe);

create table periode_paie (
    id                   bigserial primary key,
    id_entreprise        bigint not null references entreprise (id),
    mois                 date not null,
    statut               varchar(10) not null,
    validee_le           timestamp(6) with time zone,
    validee_par          varchar(100),
    creation_date        timestamp(6) with time zone not null,
    last_modified_date   timestamp(6) with time zone,
    constraint ux_periode_paie unique (id_entreprise, mois),
    constraint ck_periode_paie_mois check (extract(day from mois) = 1),
    constraint ck_periode_paie_statut check (statut in ('BROUILLON', 'VALIDEE'))
);
-- Une paie a la fois : deux brouillons reprendraient deux fois la meme avance.
create unique index ux_periode_paie_brouillon on periode_paie (id_entreprise) where statut = 'BROUILLON';

-- Le bulletin recopie ce qu'il imprime : corriger un dossier en mars ne change pas celui de janvier.
create table bulletin_paie (
    id                   bigserial primary key,
    id_periode           bigint not null references periode_paie (id) on delete cascade,
    id_employe           bigint not null references employe (id),
    matricule            varchar(20) not null,
    nom                  varchar(201) not null,
    poste                varchar(100),
    categorie            varchar(20),
    numero_cnps          varchar(30),
    niu                  varchar(30),
    numero_employeur     varchar(30),
    embauche             date not null,
    heures_hebdo         numeric(4, 1) not null,
    jours_ouvrables      numeric(5, 1) not null,
    jours_payes          numeric(5, 1) not null,
    solde_conges         numeric(6, 2),
    -- Les heures supplementaires du mois, saisies.
    hs_jour1             numeric(5, 1) not null default 0,
    hs_jour2             numeric(5, 1) not null default 0,
    hs_jour3             numeric(5, 1) not null default 0,
    hs_dimanche          numeric(5, 1) not null default 0,
    hs_nuit              numeric(5, 1) not null default 0,
    salaire_base         numeric(19, 0) not null,
    brut                 numeric(19, 0) not null,
    brut_taxable         numeric(19, 0) not null,
    base_cnps            numeric(19, 0) not null,
    retenues             numeric(19, 0) not null,
    charges_patronales   numeric(19, 0) not null,
    avances              numeric(19, 0) not null,
    net_a_payer          numeric(19, 0) not null,
    verse_le             date,
    verse_moyen          varchar(20),
    verse_reference      varchar(100),
    verse_par            varchar(100),
    creation_date        timestamp(6) with time zone not null,
    last_modified_date   timestamp(6) with time zone,
    constraint ux_bulletin_paie unique (id_periode, id_employe),
    constraint ck_bulletin_paie_net check (net_a_payer >= 0),
    constraint ck_bulletin_paie_moyen check ((verse_le is null) = (verse_moyen is null)
        and (verse_moyen is null or verse_moyen in ('ESPECES', 'VIREMENT', 'MOBILE_MONEY', 'XEN', 'CHEQUE')))
);
create index ix_bulletin_paie_employe on bulletin_paie (id_employe);

create table bulletin_ligne (
    id_bulletin          bigint not null references bulletin_paie (id) on delete cascade,
    ordre                integer not null,
    code                 varchar(20) not null,
    libelle              varchar(120) not null,
    base                 numeric(19, 2),
    taux                 numeric(9, 4),
    gain                 numeric(19, 0),
    retenue              numeric(19, 0),
    taux_patronal        numeric(9, 4),
    charge_patronale     numeric(19, 0),
    primary key (id_bulletin, ordre)
);

-- Les primes d'un seul mois : 13e mois, prime exceptionnelle, rappel.
create table bulletin_prime (
    id_bulletin          bigint not null references bulletin_paie (id) on delete cascade,
    libelle              varchar(80) not null,
    montant              numeric(19, 0) not null check (montant > 0),
    imposable            boolean not null,
    liee_au_travail      boolean not null
);
create index ix_bulletin_prime on bulletin_prime (id_bulletin);

-- Ce que chaque bulletin a repris de chaque avance : le reste a rendre s'en deduit, il ne se saisit pas.
create table avance_reprise (
    id_bulletin          bigint not null references bulletin_paie (id) on delete cascade,
    id_avance            bigint not null references avance_salaire (id),
    montant              numeric(19, 0) not null check (montant > 0),
    primary key (id_bulletin, id_avance)
);
create index ix_avance_reprise on avance_reprise (id_avance);
