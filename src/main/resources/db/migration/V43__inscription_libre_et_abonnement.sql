-- L'inscription libre des commerces et leur abonnement payant.
--
-- Un commercant s'inscrit seul depuis le lien de l'application : son commerce nait « en attente
-- d'activation ». Il peut le configurer — assistant, imports, reglages — mais pas encore vendre,
-- jusqu'a ce que l'editeur l'active. La premiere annee est offerte a compter de l'inscription ;
-- ensuite, chaque paiement recu, mensuel ou annuel, est enregistre par l'editeur et reporte
-- l'echeance.

-- Les commerces deja en base ont ete crees par l'editeur : ils sont actives d'office.
alter table entreprise add column activee boolean not null default true;
alter table entreprise add column activee_le timestamp(6) with time zone;
-- La formule en cours ; nulle pendant l'annee offerte, ou pour un commerce sans abonnement.
alter table entreprise add column formule varchar(10);
alter table entreprise
    add constraint ck_entreprise_formule check (formule is null or formule in ('MENSUELLE', 'ANNUELLE'));
-- Le dernier rappel d'echeance envoye, sous la forme « echeance/palier » : un rappel par palier et
-- par echeance, et une echeance reportee repart de zero.
alter table entreprise add column rappel_envoye varchar(30);

-- Les reglages de la plateforme : une seule ligne, tenue par l'editeur.
create table reglages_plateforme (
    id                    bigint primary key,
    prix_mensuel          numeric(19, 2),
    prix_annuel           numeric(19, 2),
    -- Comment payer : numeros Mobile Money, coordonnees bancaires, a qui s'adresser.
    instructions_paiement varchar(2000),
    creation_date         timestamp(6) with time zone not null,
    last_modified_date    timestamp(6) with time zone,
    constraint ck_reglages_plateforme_unique check (id = 1),
    constraint ck_reglages_plateforme_prix check ((prix_mensuel is null or prix_mensuel >= 0)
        and (prix_annuel is null or prix_annuel >= 0))
);

insert into reglages_plateforme (id, creation_date) values (1, now());

-- Chaque paiement recu, et ce qu'il a fait de l'echeance : l'historique que le commercant et
-- l'editeur lisent ensemble quand une date est contestee.
create table paiement_abonnement (
    id                 bigserial primary key,
    id_entreprise      bigint not null references entreprise (id),
    formule            varchar(10) not null,
    montant            numeric(19, 2) not null,
    moyen              varchar(20) not null,
    reference          varchar(100),
    paye_le            date not null,
    echeance_avant     date,
    echeance_apres     date not null,
    enregistre_par     varchar(100),
    creation_date      timestamp(6) with time zone not null,
    last_modified_date timestamp(6) with time zone,
    constraint ck_paiement_abonnement_formule check (formule in ('MENSUELLE', 'ANNUELLE')),
    constraint ck_paiement_abonnement_moyen check (moyen in ('MOBILE_MONEY', 'VIREMENT', 'ESPECES', 'CARTE', 'AUTRE')),
    constraint ck_paiement_abonnement_montant check (montant >= 0)
);

create index ix_paiement_abonnement_entreprise on paiement_abonnement (id_entreprise, paye_le desc);
