package com.jumpy.tech.gestionstock.gestiondestock.fiscal;

import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.BilanDto;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.DeclarationDto;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.DepenseDto;
import com.jumpy.tech.gestionstock.gestiondestock.fiscal.FiscalDtos.PosteDto;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Le bilan de gestion, les depenses et les declarations de la periode, pour le comptable. */
@Component
public class ClasseurBilan {

    public byte[] ecrire(String commerce, BilanDto bilan, List<DepenseDto> depenses, List<DeclarationDto> declarations) {
        try (XSSFWorkbook classeur = new XSSFWorkbook(); ByteArrayOutputStream sortie = new ByteArrayOutputStream()) {
            Styles s = new Styles(classeur);
            String titre = commerce + " – " + Declarations.periode(bilan.debut(), bilan.fin()) + (bilan.enCours() ? " (période en cours)" : "");
            bilan(classeur.createSheet("Bilan"), s, titre, bilan);
            depenses(classeur.createSheet("Dépenses"), s, titre, depenses);
            declarations(classeur.createSheet("Déclarations"), s, titre, declarations);
            aLire(classeur.createSheet("À lire"), s, titre, bilan.alertes());
            classeur.write(sortie);
            return sortie.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Le classeur n'a pas pu être écrit", e);
        }
    }

    private void bilan(Sheet f, Styles s, String titre, BilanDto b) {
        List<String> colonnes = new ArrayList<>(List.of("Poste"));
        b.mois().forEach(m -> colonnes.add(Declarations.periode(m, m.plusMonths(1).minusDays(1))));
        colonnes.add("Total");
        colonnes.add("Période d'avant");
        int l = entete(f, s, titre, colonnes);
        int mois = b.mois().size();
        for (PosteDto p : b.postes()) {
            l = poste(f, s, l, p, mois);
        }
        l++;
        if (!b.horsResultat().isEmpty()) {
            texte(f.createRow(l++), 0, "Pour information, hors bénéfice", s.gras);
            for (PosteDto p : b.horsResultat()) {
                l = poste(f, s, l, p, mois);
            }
        }
        f.setColumnWidth(0, 52 * 256);
        for (int i = 1; i <= mois + 2; i++) {
            f.setColumnWidth(i, 17 * 256);
        }
    }

    private static int poste(Sheet f, Styles s, int l, PosteDto p, int mois) {
        Row r = f.createRow(l);
        texte(r, 0, p.libelle(), p.total() ? s.gras : null);
        CellStyle style = p.total() ? s.total : s.montant;
        for (int i = 0; i < mois; i++) {
            nombre(r, 1 + i, p.parMois().get(i), style);
        }
        var total = r.createCell(1 + mois, CellType.FORMULA);
        total.setCellFormula("SUM(B" + (l + 1) + ":" + CellReference.convertNumToColString(mois) + (l + 1) + ")");
        total.setCellStyle(s.total);
        nombre(r, 2 + mois, p.precedent(), style);
        return l + 1;
    }

    private void depenses(Sheet f, Styles s, String titre, List<DepenseDto> depenses) {
        int l = entete(f, s, titre, List.of("Jour", "Nature", "Libellé", "Fournisseur", "NIU du fournisseur", "Payé par", "Référence",
                "Montant payé", "Dont TVA", "TVA récupérable", "Pourquoi la TVA ne se récupère pas"));
        int premiere = l;
        for (DepenseDto d : depenses) {
            Row r = f.createRow(l++);
            jour(r, 0, d.jour(), s);
            texte(r, 1, d.categorie().libelle(), null);
            texte(r, 2, d.libelle(), null);
            texte(r, 3, d.fournisseur(), null);
            texte(r, 4, d.niuFournisseur(), null);
            texte(r, 5, moyen(d), null);
            texte(r, 6, d.reference(), null);
            nombre(r, 7, d.montantTtc(), s.montant);
            nombre(r, 8, d.montantTva(), s.montant);
            nombre(r, 9, d.tvaDeductible(), s.montant);
            texte(r, 10, d.tvaRefusee(), null);
        }
        if (l > premiere) {
            Row r = f.createRow(l);
            texte(r, 0, "Total", s.gras);
            for (int c = 7; c <= 9; c++) {
                String col = CellReference.convertNumToColString(c);
                var cellule = r.createCell(c, CellType.FORMULA);
                cellule.setCellFormula("SUM(" + col + (premiere + 1) + ":" + col + l + ")");
                cellule.setCellStyle(s.total);
            }
        }
        int[] largeurs = {12, 26, 34, 26, 20, 16, 20, 16, 14, 16, 60};
        for (int i = 0; i < largeurs.length; i++) {
            f.setColumnWidth(i, largeurs[i] * 256);
        }
    }

    private void declarations(Sheet f, Styles s, String titre, List<DeclarationDto> declarations) {
        int l = entete(f, s, titre, List.of("Déclaration", "À faire avant le", "État", "Montant", "Crédit de TVA reporté", "Faite le", "Référence"));
        for (DeclarationDto d : declarations) {
            Row r = f.createRow(l++);
            texte(r, 0, d.titre(), s.gras);
            jour(r, 1, d.echeance(), s);
            texte(r, 2, switch (d.etat()) {
                case EN_COURS -> "Période en cours";
                case A_FAIRE -> "À faire";
                case EN_RETARD -> "En retard";
                case FAITE -> "Faite";
            }, null);
            if (d.montant() != null) {
                nombre(r, 3, d.montant(), s.total);
            }
            nombre(r, 4, d.creditReporte(), s.montant);
            jour(r, 5, d.faiteLe(), s);
            texte(r, 6, d.reference(), null);
            for (LigneDeclaration x : d.lignes()) {
                r = f.createRow(l++);
                texte(r, 0, "    " + x.getLibelle(), null);
                nombre(r, 3, x.getMontant(), s.montant);
            }
        }
        int[] largeurs = {52, 16, 18, 16, 20, 12, 24};
        for (int i = 0; i < largeurs.length; i++) {
            f.setColumnWidth(i, largeurs[i] * 256);
        }
    }

    private void aLire(Sheet f, Styles s, String titre, List<String> alertes) {
        texte(f.createRow(0), 0, titre, s.titre);
        List<String> phrases = new ArrayList<>(alertes);
        phrases.add("Ce bilan de gestion vient des ventes, des achats, des dépenses et des paies enregistrés dans GestionStock.");
        phrases.add("Il ne remplace pas le bilan comptable OHADA : il n'a ni amortissements, ni variation de stock, ni emprunts, ni apports.");
        phrases.add("La TVA récupérable n'est pas comptée dans les dépenses. Celle qui ne se récupère pas y reste.");
        phrases.add("L'impôt affiché est une estimation. Le montant dû se vérifie avec le centre des impôts ou le comptable.");
        int l = 2;
        for (String phrase : phrases) {
            texte(f.createRow(l++), 0, phrase, s.paragraphe);
        }
        f.setColumnWidth(0, 110 * 256);
    }

    private static String moyen(DepenseDto d) {
        if (d.moyen() == null) {
            return "À payer";
        }
        return switch (d.moyen()) {
            case ESPECES -> "Espèces";
            case MOBILE_MONEY -> "Mobile money";
            case VIREMENT -> "Virement";
            case CHEQUE -> "Chèque";
            case BON_ACHAT -> "Bon d'achat";
            case XEN -> "Xen";
            case AUTRE -> "Autre";
        };
    }

    private static int entete(Sheet f, Styles s, String titre, List<String> colonnes) {
        texte(f.createRow(0), 0, titre, s.titre);
        Row r = f.createRow(2);
        for (int i = 0; i < colonnes.size(); i++) {
            texte(r, i, colonnes.get(i), s.colonne);
        }
        f.createFreezePane(1, 3);
        f.getPrintSetup().setLandscape(true);
        f.setFitToPage(true);
        f.getPrintSetup().setFitHeight((short) 0);
        return 3;
    }

    /** Un texte saisi reste un texte : `setCellValue` n'en fait jamais une formule. */
    private static void texte(Row r, int colonne, String valeur, CellStyle style) {
        var c = r.createCell(colonne);
        c.setCellValue(valeur == null ? "" : valeur);
        if (style != null) {
            c.setCellStyle(style);
        }
    }

    private static void nombre(Row r, int colonne, BigDecimal valeur, CellStyle style) {
        var c = r.createCell(colonne);
        c.setCellValue(valeur == null ? 0 : valeur.doubleValue());
        c.setCellStyle(style);
    }

    private static void jour(Row r, int colonne, LocalDate valeur, Styles s) {
        if (valeur != null) {
            var c = r.createCell(colonne);
            c.setCellValue(valeur);
            c.setCellStyle(s.jour);
        }
    }

    private static final class Styles {
        private final CellStyle titre;
        private final CellStyle colonne;
        private final CellStyle montant;
        private final CellStyle total;
        private final CellStyle gras;
        private final CellStyle jour;
        private final CellStyle paragraphe;

        private Styles(XSSFWorkbook c) {
            Font fort = c.createFont();
            fort.setBold(true);
            Font grand = c.createFont();
            grand.setBold(true);
            grand.setFontHeightInPoints((short) 14);
            titre = c.createCellStyle();
            titre.setFont(grand);
            colonne = c.createCellStyle();
            colonne.setFont(fort);
            colonne.setWrapText(true);
            colonne.setFillForegroundColor(IndexedColors.LIGHT_GREEN.getIndex());
            colonne.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            short francs = c.createDataFormat().getFormat("#,##0");
            montant = c.createCellStyle();
            montant.setDataFormat(francs);
            total = c.createCellStyle();
            total.setFont(fort);
            total.setDataFormat(francs);
            gras = c.createCellStyle();
            gras.setFont(fort);
            jour = c.createCellStyle();
            jour.setDataFormat(c.createDataFormat().getFormat("dd/mm/yyyy"));
            paragraphe = c.createCellStyle();
            paragraphe.setWrapText(true);
        }
    }
}
