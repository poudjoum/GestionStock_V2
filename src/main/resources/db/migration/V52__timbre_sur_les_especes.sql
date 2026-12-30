-- Le timbre de 1 % sur les paiements en especes (loi de finances 2027, article 470 ter du CGI).
--
-- Il est garde a cote du montant et non dedans : le montant regle la facture, le timbre est de
-- l'argent de l'Etat que le client remet en plus. Les melanger ferait passer une facture pour reglee
-- avant l'heure, ou le timbre pour une vente.
alter table reglement add column timbre numeric(19, 0) not null default 0;
alter table reglement add constraint ck_reglement_timbre check (timbre >= 0 and (timbre = 0 or mode = 'ESPECES'));
