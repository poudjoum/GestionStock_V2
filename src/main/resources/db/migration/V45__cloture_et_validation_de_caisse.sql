-- La cloture des tiroirs et leur validation par le gerant.

-- Deux reglages par commerce.
--
-- `caisse_obligatoire` : refuser de vendre au comptoir, ou d'encaisser des especes ou un cheque,
-- sans tiroir ouvert. Faux pour les commerces deja en place : l'imposer d'un coup, au deploiement,
-- bloquerait des caissiers qui n'ont jamais ouvert de caisse. L'administrateur l'active quand son
-- equipe est prete.
--
-- `seuil_ecart_caisse` : au-dela, un ecart constate a la validation previent l'administrateur.
-- Zero par defaut : tout ecart est signale.
alter table entreprise add column caisse_obligatoire boolean not null default false;
alter table entreprise add column seuil_ecart_caisse numeric(19, 2) not null default 0;
alter table entreprise add constraint ck_entreprise_seuil_ecart_caisse check (seuil_ecart_caisse >= 0);

-- Un versement de cheques en porte souvent plusieurs : sans leur nombre, le tiroir ne saurait plus
-- combien de cheques il doit encore contenir.
alter table mouvement_caisse add column nombre_cheques integer;
alter table mouvement_caisse add constraint ck_mouvement_caisse_cheques check (
    (mode = 'ESPECES' and nombre_cheques is null) or (mode = 'CHEQUE' and nombre_cheques >= 1));
