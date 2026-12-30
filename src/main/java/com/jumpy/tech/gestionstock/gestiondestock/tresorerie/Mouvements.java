package com.jumpy.tech.gestionstock.gestiondestock.tresorerie;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import com.jumpy.tech.gestionstock.gestiondestock.entities.ModeReglement;
import com.jumpy.tech.gestionstock.gestiondestock.promotion.Calendrier;
import com.jumpy.tech.gestionstock.gestiondestock.tresorerie.TresorerieDtos.Nature;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;

/**
 * Tout l'argent qui entre et sort du commerce, lu la ou il a ete note : encaissements, caisse, depenses,
 * fournisseurs, salaires. Rien n'est recopie : corriger une vente ou une paie corrige le solde.
 */
@Component
public class Mouvements {

    /**
     * Un montant positif entre, un negatif sort. `compte` est nul quand seul le moyen de paiement est
     * connu : c'est l'affectation du moyen, ce jour-la, qui dit alors ou l'argent est tombe.
     *
     * Un versement a la banque quitte la caisse et arrive au compte des virements ; remis au coffre ou au
     * gerant, l'argent reste dans la caisse du commerce. L'ecart d'un tiroir compte une fois valide.
     */
    private static final String TOUT = """
            select cast(r.date_reglement at time zone :zone as date) as jour, r.mode as moyen, cast(null as bigint) as compte,
                   r.montant + r.timbre as montant, 'ENCAISSEMENT' as nature, 'Facture ' || f.numero as libelle, r.id as source
            from reglement r join facture f on f.id = r.id_facture
            where r.id_entreprise = :entreprise and r.mode <> 'BON_ACHAT'
            union all
            select cast(m.date_mouvement at time zone :zone as date), m.mode, null, -m.montant, 'SORTIE_CAISSE', m.motif, m.id
            from mouvement_caisse m where m.id_entreprise = :entreprise and m.type = 'SORTIE'
              and not exists (select 1 from reglement_fournisseur p where p.id_mouvement_caisse = m.id)
            union all
            select cast(m.date_mouvement at time zone :zone as date), x.moyen, null, x.sens * m.montant, 'VERSEMENT', m.motif, m.id
            from mouvement_caisse m cross join lateral (values (m.mode, -1), (cast('VIREMENT' as varchar), 1)) as x(moyen, sens)
            where m.id_entreprise = :entreprise and m.type = 'VERSEMENT' and m.destination = 'BANQUE'
            union all
            select cast(s.cloturee_le at time zone :zone as date), x.moyen, null, x.ecart, 'ECART_CAISSE',
                   coalesce(s.observation_validation, 'Écart de caisse'), s.id
            from session_caisse s cross join lateral (values (cast('ESPECES' as varchar), s.ecart_especes), (cast('CHEQUE' as varchar), s.ecart_cheques)) as x(moyen, ecart)
            where s.id_entreprise = :entreprise and s.statut = 'VALIDEE' and x.ecart <> 0
            union all
            select d.jour, d.moyen, d.id_compte, -d.montant_ttc, 'DEPENSE', d.libelle, d.id
            from depense d where d.id_entreprise = :entreprise and d.id_facture_fournisseur is null
            union all
            select p.jour, p.moyen, p.id_compte, -p.montant, 'FOURNISSEUR',
                   concat_ws(' ', x.prenom, x.nom) || ' : ' || coalesce('facture ' || f.numero, f.libelle), p.id
            from reglement_fournisseur p join facture_fournisseur f on f.id = p.id_facture join fournisseur x on x.id = f.id_fournisseur
            where p.id_entreprise = :entreprise
            union all
            select b.verse_le, b.verse_moyen, null, -b.net_a_payer, 'SALAIRE', b.nom, b.id
            from bulletin_paie b join periode_paie p on p.id = b.id_periode
            where p.id_entreprise = :entreprise and b.verse_le is not null and b.net_a_payer > 0
            union all
            select a.versee_le, a.moyen, null, -a.montant, 'AVANCE', concat_ws(' ', e.prenoms, e.nom), a.id
            from avance_salaire a join employe e on e.id = a.id_employe where e.id_entreprise = :entreprise and a.annulee = false
            union all
            select o.jour, null, x.compte, x.montant, o.type, o.motif, o.id
            from operation_compte o cross join lateral (values
                (o.id_compte, case when o.type in ('APPORT', 'AJUSTEMENT') then o.montant else -o.montant end),
                (o.id_compte_destination, o.montant)) as x(compte, montant)
            where o.id_entreprise = :entreprise and x.compte is not null
            """;

    private final EntityManager em;
    private final Calendrier calendrier;

    public Mouvements(EntityManager em, Calendrier calendrier) {
        this.em = em;
        this.calendrier = calendrier;
    }

    record Total(LocalDate jour, ModeReglement moyen, Long compte, BigDecimal montant) {
    }

    record Mouvement(LocalDate jour, ModeReglement moyen, Long compte, BigDecimal montant, Nature nature, String libelle, Long source) {
    }

    /** Par jour, moyen et compte : de quoi calculer les soldes sans relire chaque vente. Entrees et sorties a part. */
    List<Total> totaux(Long entreprise, LocalDate debut, LocalDate fin) {
        return lire("select m.jour, m.moyen, m.compte, sum(m.montant) from (" + TOUT + ") m where m.jour between :debut and :fin "
                + "group by m.jour, m.moyen, m.compte, m.montant > 0", entreprise, debut, fin).stream()
                .map(l -> new Total(jour(l[0]), moyen(l[1]), entier(l[2]), montant(l[3]))).toList();
    }

    List<Mouvement> detail(Long entreprise, LocalDate debut, LocalDate fin) {
        return lire("select m.jour, m.moyen, m.compte, m.montant, m.nature, m.libelle, m.source from (" + TOUT + ") m "
                + "where m.jour between :debut and :fin order by m.jour, m.nature, m.source", entreprise, debut, fin).stream()
                .map(l -> new Mouvement(jour(l[0]), moyen(l[1]), entier(l[2]), montant(l[3]), Nature.valueOf((String) l[4]), (String) l[5], entier(l[6])))
                .toList();
    }

    @SuppressWarnings("unchecked")
    private List<Object[]> lire(String sql, Long entreprise, LocalDate debut, LocalDate fin) {
        // Le solde se lit souvent juste apres une ecriture de la meme transaction.
        em.flush();
        Query q = em.createNativeQuery(sql);
        q.setParameter("zone", calendrier.fuseau().getId());
        q.setParameter("entreprise", entreprise);
        q.setParameter("debut", debut);
        q.setParameter("fin", fin);
        return q.getResultList();
    }

    static LocalDate jour(Object v) {
        return v instanceof Date d ? d.toLocalDate() : (LocalDate) v;
    }

    private static ModeReglement moyen(Object v) {
        return v == null ? null : ModeReglement.valueOf((String) v);
    }

    private static Long entier(Object v) {
        return v == null ? null : ((Number) v).longValue();
    }

    private static BigDecimal montant(Object v) {
        return (BigDecimal) v;
    }
}
