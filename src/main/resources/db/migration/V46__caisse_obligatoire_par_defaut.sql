-- La caisse devient obligatoire pour vendre, d'office.
--
-- V45 la laissait desactivee pour ne pas bloquer d'un coup les caissiers deja en place. Decision
-- du 2026-12-08 : une vente faite sans tiroir ouvert echappe au controle du gerant, l'obligation
-- s'applique donc a tous les commerces, anciens comme nouveaux. L'administrateur peut toujours
-- la desactiver dans le controle des caisses.
alter table entreprise alter column caisse_obligatoire set default true;
update entreprise set caisse_obligatoire = true;
