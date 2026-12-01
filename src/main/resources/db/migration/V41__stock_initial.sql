-- Le stock de depart d'un article, pose par l'import du catalogue : un motif a part, pour que le
-- rapport des pertes ne le compte pas comme un surplus d'inventaire.

alter table mvt_stk
    drop constraint ck_mvt_stk_motif;

alter table mvt_stk
    add constraint ck_mvt_stk_motif
        check (motif is null or motif in
            ('LIVRAISON_COMMANDE', 'VENTE', 'ANNULATION_VENTE', 'CORRECTION_VENTE',
             'SAISIE_MANUELLE', 'INVENTAIRE',
             'PERTE', 'CASSE', 'PEREMPTION', 'RETOUR_FOURNISSEUR', 'RETOUR_CLIENT',
             'CONSOMMATION_INTERNE', 'TRANSFERT_SORTIE', 'TRANSFERT_ENTREE',
             'STOCK_INITIAL'));
