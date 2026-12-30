package com.jumpy.tech.gestionstock.gestiondestock.fiscal;

import com.jumpy.tech.gestionstock.gestiondestock.promotion.Calendrier;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.TreeMap;

/**
 * Les chiffres du commerce, mois par mois, tous sites confondus : l'impot se declare par commerce.
 *
 * Les ventes sont celles du rapport « Ventes et marge » (hors taxe, au jour de la vente) et la TVA
 * celle de l'ecran « Comptabilite » (au jour de la facture) : trois ecrans, les memes nombres.
 */
@Component
public class LecteurChiffres {

    /** Le cout moyen d'achat, pour les ventes d'avant que le cout soit fige sur la ligne. */
    private static final String COUTS = """
            left join (select id_article,
                              sum(quantite_livree * prix_unitaire) / nullif(sum(quantite_livree * contenance), 0) as cout
                       from ligne_cmnde_fournisseur where quantite_livree > 0 group by id_article) c
                   on c.id_article = l.id_article
            """;
    /** `TypeMvtStk.SORTIE`, tel que la colonne le garde. */
    private static final int SORTIE = 1;
    private static final String AU_MOIS = " at time zone :zone, 'YYYY-MM')";

    private final EntityManager em;
    private final Calendrier calendrier;

    public LecteurChiffres(EntityManager em, Calendrier calendrier) {
        this.em = em;
        this.calendrier = calendrier;
    }

    /** Un mois par entree, de `debut` a `fin` compris, meme vide. */
    public TreeMap<YearMonth, ChiffresDuMois> lire(Long entreprise, YearMonth debut, YearMonth fin) {
        TreeMap<YearMonth, ChiffresDuMois> mois = new TreeMap<>();
        for (YearMonth m = debut; !m.isAfter(fin); m = m.plusMonths(1)) {
            mois.put(m, new ChiffresDuMois());
        }
        for (Object[] l : instants("select to_char(v.date_vente" + AU_MOIS + ", coalesce(sum(l.quantite * l.prix_unitaire), 0), "
                + "coalesce(sum(l.quantite * l.contenance * coalesce(l.cout_unitaire, c.cout)), 0), "
                + "coalesce(sum(case when coalesce(l.cout_unitaire, c.cout) is null then l.quantite * l.prix_unitaire end), 0) "
                + "from ligne_vente l join vente v on v.id = l.id_vente " + COUTS
                + "where v.annulee = false and v.id_entreprise = :entreprise and v.date_vente >= :debut and v.date_vente < :fin group by 1",
                entreprise, debut, fin)) {
            ChiffresDuMois m = mois.get(YearMonth.parse((String) l[0]));
            m.ventes = franc(l[1]);
            m.cout = franc(l[2]);
            m.ventesSansCout = franc(l[3]);
        }
        for (Object[] l : instants("select to_char(v.date_vente" + AU_MOIS + ", count(distinct v.id), coalesce(sum(l.quantite * l.prix_unitaire), 0) "
                + "from ligne_vente l join vente v on v.id = l.id_vente "
                + "where v.annulee = false and v.id_entreprise = :entreprise and v.date_vente >= :debut and v.date_vente < :fin "
                + "and not exists (select 1 from facture f where f.id_vente = v.id and f.annulee = false) group by 1",
                entreprise, debut, fin)) {
            ChiffresDuMois m = mois.get(YearMonth.parse((String) l[0]));
            m.ventesSansFacture = ((Number) l[1]).longValue();
            m.montantSansFacture = franc(l[2]);
        }
        for (Object[] l : instants("select to_char(f.date_emission" + AU_MOIS + ", coalesce(sum(f.total_tva), 0) from facture f "
                + "where f.annulee = false and f.id_entreprise = :entreprise and f.date_emission >= :debut and f.date_emission < :fin group by 1",
                entreprise, debut, fin)) {
            mois.get(YearMonth.parse((String) l[0])).tvaCollectee = franc(l[1]);
        }
        // Des 2027, la TVA se declare sur une base arrondie au millier, taux par taux.
        for (Object[] l : instants("select to_char(f.date_emission" + AU_MOIS + ", coalesce(x.taux_tva, 0), sum(x.montant_ht), sum(x.montant_tva) "
                + "from ligne_facture x join facture f on f.id = x.id_facture where f.annulee = false and f.tva_applicable "
                + "and f.id_entreprise = :entreprise and f.date_emission >= :debut and f.date_emission < :fin group by 1, 2",
                entreprise, debut, fin)) {
            YearMonth m = YearMonth.parse((String) l[0]);
            if (m.getYear() >= CalculFiscal.LOI_2027) {
                BigDecimal due = CalculFiscal.impot(CalculFiscal.base((BigDecimal) l[2], m.getYear())
                        .multiply((BigDecimal) l[1]).movePointLeft(2), m.getYear());
                mois.get(m).arrondiTva = mois.get(m).arrondiTva.add(((BigDecimal) l[3]).subtract(due));
            }
        }
        mois.values().forEach(m -> m.arrondiTva = CalculFiscal.franc(m.arrondiTva));
        for (Object[] l : instants("select to_char(r.date_reglement" + AU_MOIS + ", sum(r.timbre) from reglement r where r.timbre > 0 "
                + "and r.id_entreprise = :entreprise and r.date_reglement >= :debut and r.date_reglement < :fin group by 1",
                entreprise, debut, fin)) {
            mois.get(YearMonth.parse((String) l[0])).timbre = franc(l[1]);
        }
        // Un surplus d'inventaire vient en moins des pertes.
        for (Object[] l : instants("select to_char(l.date_mvt" + AU_MOIS + ", coalesce(sum((case when l.type_mvt = " + SORTIE
                + " then 1 else -1 end) * l.quantite * coalesce(l.cout_unitaire, c.cout)), 0) from mvt_stk l " + COUTS
                + "where l.motif in ('CASSE', 'PERTE', 'PEREMPTION', 'INVENTAIRE', 'CONSOMMATION_INTERNE') "
                + "and l.id_entreprise = :entreprise and l.date_mvt >= :debut and l.date_mvt < :fin group by 1", entreprise, debut, fin)) {
            mois.get(YearMonth.parse((String) l[0])).pertes = franc(l[1]);
        }
        // Les marchandises payees au tiroir comptent quand elles se vendent, comme les autres.
        for (Object[] l : instants("select to_char(s.date_mouvement" + AU_MOIS + ", coalesce(nullif(trim(s.categorie), ''), 'Sans catégorie'), sum(s.montant) "
                + "from mouvement_caisse s where s.type = 'SORTIE' and s.id_entreprise = :entreprise "
                + "and s.date_mouvement >= :debut and s.date_mouvement < :fin and coalesce(s.categorie, '') not ilike 'achat%' group by 1, 2",
                entreprise, debut, fin)) {
            mois.get(YearMonth.parse((String) l[0])).sortiesDeCaisse.merge((String) l[1], franc(l[2]), BigDecimal::add);
        }
        for (Object[] l : jours("select to_char(d.jour, 'YYYY-MM'), d.categorie, sum(d.montant_ttc - d.tva_deductible) from depense d "
                + "where d.id_entreprise = :entreprise and d.jour >= :debut and d.jour < :fin group by 1, 2", entreprise, debut, fin)) {
            mois.get(YearMonth.parse((String) l[0])).depenses.put(CategorieDepense.valueOf((String) l[1]), franc(l[2]));
        }
        for (Object[] l : jours("select to_char(d.mois_tva, 'YYYY-MM'), sum(d.tva_deductible) from depense d "
                + "where d.id_entreprise = :entreprise and d.mois_tva >= :debut and d.mois_tva < :fin group by 1", entreprise, debut, fin)) {
            mois.get(YearMonth.parse((String) l[0])).tvaDeductible = franc(l[1]);
        }
        for (Object[] l : jours("select to_char(p.mois, 'YYYY-MM'), p.statut, coalesce(sum(b.brut), 0), coalesce(sum(b.charges_patronales), 0) "
                + "from periode_paie p left join bulletin_paie b on b.id_periode = p.id "
                + "where p.id_entreprise = :entreprise and p.mois >= :debut and p.mois < :fin group by 1, 2", entreprise, debut, fin)) {
            ChiffresDuMois m = mois.get(YearMonth.parse((String) l[0]));
            m.paieEnBrouillon = "BROUILLON".equals(l[1]);
            m.paieValidee = !m.paieEnBrouillon;
            if (m.paieValidee) {
                m.salaires = franc(l[2]);
                m.chargesPatronales = franc(l[3]);
            }
        }
        for (Object[] l : jours("select to_char(p.mois, 'YYYY-MM'), x.code, sum(coalesce(x.retenue, 0) + coalesce(x.charge_patronale, 0)) "
                + "from periode_paie p join bulletin_paie b on b.id_periode = p.id join bulletin_ligne x on x.id_bulletin = b.id "
                + "where p.statut = 'VALIDEE' and p.id_entreprise = :entreprise and p.mois >= :debut and p.mois < :fin group by 1, 2",
                entreprise, debut, fin)) {
            mois.get(YearMonth.parse((String) l[0])).cotisations.put((String) l[1], franc(l[2]));
        }
        return mois;
    }

    private List<Object[]> instants(String sql, Long entreprise, YearMonth debut, YearMonth fin) {
        Query q = em.createNativeQuery(sql);
        q.setParameter("zone", calendrier.fuseau().getId());
        q.setParameter("debut", debut.atDay(1).atStartOfDay(calendrier.fuseau()).toOffsetDateTime());
        q.setParameter("fin", fin.plusMonths(1).atDay(1).atStartOfDay(calendrier.fuseau()).toOffsetDateTime());
        return lignes(q, entreprise);
    }

    private List<Object[]> jours(String sql, Long entreprise, YearMonth debut, YearMonth fin) {
        Query q = em.createNativeQuery(sql);
        q.setParameter("debut", debut.atDay(1));
        LocalDate apres = fin.plusMonths(1).atDay(1);
        q.setParameter("fin", apres);
        return lignes(q, entreprise);
    }

    @SuppressWarnings("unchecked")
    private static List<Object[]> lignes(Query q, Long entreprise) {
        q.setParameter("entreprise", entreprise);
        return q.getResultList();
    }

    private static BigDecimal franc(Object valeur) {
        return CalculFiscal.franc(valeur instanceof BigDecimal b ? b : new BigDecimal(valeur.toString()));
    }
}
