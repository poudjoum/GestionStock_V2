-- Un commerce qui adopte la RH a deja une equipe : des comptes pour ouvrir l'application. Le dossier
-- d'employe peut desormais dire de quel compte il est le dossier. Le lien est facultatif dans les deux
-- sens : le gardien n'a pas de compte, le comptable externe n'est pas employe.
alter table employe add column id_utilisateur bigint references utilisateur (id) on delete set null;
create unique index ux_employe_utilisateur on employe (id_utilisateur) where id_utilisateur is not null;

-- Les comptes que le commerce a ecartes : on ne les propose plus. Une table a part, et non une colonne
-- du compte : le compte ne sait rien des ressources humaines.
create table compte_hors_personnel (
    id_utilisateur  bigint primary key references utilisateur (id) on delete cascade
);
