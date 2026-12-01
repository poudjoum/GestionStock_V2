-- Le prix d'achat declare sur la fiche : le cout d'un article tant qu'aucune commande
-- fournisseur ne l'a encore fait entrer. Sans lui, un magasin qui s'installe n'a ni marge ni
-- valeur de stock avant sa premiere livraison.

alter table article add column prix_achat_ht numeric(19, 4);

alter table article
    add constraint ck_article_prix_achat_ht check (prix_achat_ht is null or prix_achat_ht >= 0);
