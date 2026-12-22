package com.jumpy.tech.gestionstock.gestiondestock.paie;

import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.BulletinDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.CotisationDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.LigneDto;
import com.jumpy.tech.gestionstock.gestiondestock.paie.PaieDtos.PeriodeDetailDto;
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
import java.util.List;

/** Le livre de paie du mois et ce qu'il faut declarer, en classeur : trois onglets pour le comptable. */
@Component
public class ClasseurPaie {

    public byte[] ecrire(String commerce, String numeroEmployeur, PeriodeDetailDto periode, List<BulletinDto> bulletins) {
        try (XSSFWorkbook classeur = new XSSFWorkbook(); ByteArrayOutputStream sortie = new ByteArrayOutputStream()) {
            Styles s = new Styles(classeur);
            String titre = commerce + " – paie de " + periode.periode().mois().toString().substring(0, 7)
                    + (periode.periode().statut() == StatutPeriode.BROUILLON ? " (BROUILLON)" : "");
            livre(classeur.createSheet("Livre de paie"), s, titre, bulletins);
            cnps(classeur.createSheet("CNPS"), s, titre + " – employeur " + (numeroEmployeur == null ? "?" : numeroEmployeur), bulletins);
            declarer(classeur.createSheet("À déclarer"), s, titre, periode.cotisations());
            classeur.write(sortie);
            return sortie.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Le classeur n'a pas pu être écrit", e);
        }
    }

    private void livre(Sheet f, Styles s, String titre, List<BulletinDto> bulletins) {
        int l = entete(f, s, titre, "Matricule", "Nom", "Poste", "Jours payés", "Salaire de base", "Brut", "Brut taxable",
                "CNPS", "IRPP", "CAC", "Crédit foncier", "Redevance audiovisuelle", "Développement local", "Avances", "Net à payer",
                "Charges patronales", "Versé le", "Moyen");
        int premiere = l;
        for (BulletinDto b : bulletins) {
            Row r = f.createRow(l++);
            texte(r, 0, b.resume().matricule());
            texte(r, 1, b.resume().nom());
            texte(r, 2, b.resume().poste());
            nombre(r, 3, b.joursPayes(), s.nombre);
            BigDecimal[] montants = {retenueOuGain(b, "SALAIRE"), b.resume().brut(), b.brutTaxable(), retenueOuGain(b, "PENSION"),
                    retenueOuGain(b, "IRPP"), retenueOuGain(b, "CAC"), retenueOuGain(b, "CFC"), retenueOuGain(b, "RAV"),
                    retenueOuGain(b, "TDL"), b.resume().avances(), b.resume().netAPayer(), b.resume().chargesPatronales()};
            for (int i = 0; i < montants.length; i++) {
                nombre(r, 4 + i, montants[i], s.montant);
            }
            texte(r, 16, b.resume().verseLe() == null ? null : b.resume().verseLe().toString());
            texte(r, 17, b.resume().verseMoyen() == null ? null : b.resume().verseMoyen().name());
        }
        totaux(f, s, l, premiere, 4, 15);
        largeurs(f, 18);
    }

    private void cnps(Sheet f, Styles s, String titre, List<BulletinDto> bulletins) {
        int l = entete(f, s, titre, "Numéro CNPS", "Nom", "Jours payés", "Salaire cotisable (non plafonné)", "Salaire plafonné",
                "Pension salarié", "Pension employeur", "Prestations familiales", "Accidents du travail", "Total CNPS");
        int premiere = l;
        for (BulletinDto b : bulletins) {
            Row r = f.createRow(l++);
            texte(r, 0, b.numeroCnps());
            texte(r, 1, b.resume().nom());
            nombre(r, 2, b.joursPayes(), s.nombre);
            nombre(r, 3, b.brutTaxable(), s.montant);
            nombre(r, 4, b.baseCnps(), s.montant);
            BigDecimal[] parts = {retenueOuGain(b, "PENSION"), charge(b, "PENSION"), charge(b, "FAMILLE"), charge(b, "RISQUE")};
            for (int i = 0; i < parts.length; i++) {
                nombre(r, 5 + i, parts[i], s.montant);
            }
            var total = r.createCell(9, CellType.FORMULA);
            total.setCellFormula("SUM(F" + l + ":I" + l + ")");
            total.setCellStyle(s.montant);
        }
        totaux(f, s, l, premiere, 3, 9);
        largeurs(f, 10);
    }

    private void declarer(Sheet f, Styles s, String titre, List<CotisationDto> cotisations) {
        int l = entete(f, s, titre, "Organisme", "Cotisation", "Part salarié", "Part employeur", "Total");
        int premiere = l;
        for (CotisationDto c : cotisations) {
            Row r = f.createRow(l++);
            texte(r, 0, c.organisme());
            texte(r, 1, c.libelle());
            nombre(r, 2, c.salarie(), s.montant);
            nombre(r, 3, c.employeur(), s.montant);
            nombre(r, 4, c.total(), s.montant);
        }
        totaux(f, s, l, premiere, 2, 4);
        largeurs(f, 5);
    }

    private static BigDecimal retenueOuGain(BulletinDto b, String code) {
        return b.lignes().stream().filter(l -> l.code().equals(code))
                .map(l -> l.retenue() != null ? l.retenue() : l.gain() != null ? l.gain() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal charge(BulletinDto b, String code) {
        return b.lignes().stream().filter(l -> l.code().equals(code)).map(LigneDto::chargePatronale)
                .filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static int entete(Sheet f, Styles s, String titre, String... colonnes) {
        Row r = f.createRow(0);
        texte(r, 0, titre);
        r.getCell(0).setCellStyle(s.titre);
        r = f.createRow(2);
        for (int i = 0; i < colonnes.length; i++) {
            texte(r, i, colonnes[i]);
            r.getCell(i).setCellStyle(s.colonne);
        }
        f.createFreezePane(0, 3);
        f.getPrintSetup().setLandscape(true);
        f.setFitToPage(true);
        f.getPrintSetup().setFitHeight((short) 0);
        return 3;
    }

    private static void totaux(Sheet f, Styles s, int ligne, int premiere, int de, int a) {
        if (ligne == premiere) {
            return;
        }
        Row r = f.createRow(ligne);
        texte(r, 0, "Total");
        r.getCell(0).setCellStyle(s.total);
        for (int c = de; c <= a; c++) {
            String col = CellReference.convertNumToColString(c);
            var cellule = r.createCell(c, CellType.FORMULA);
            cellule.setCellFormula("SUM(" + col + (premiere + 1) + ":" + col + ligne + ")");
            cellule.setCellStyle(s.total);
        }
    }

    /** Une largeur fixe : mesurer le texte demande des polices que le serveur n'a pas. */
    private static void largeurs(Sheet f, int colonnes) {
        for (int i = 0; i < colonnes; i++) {
            f.setColumnWidth(i, (i == 1 ? 32 : 17) * 256);
        }
    }

    private static void texte(Row r, int colonne, String valeur) {
        r.createCell(colonne).setCellValue(valeur == null ? "" : valeur);
    }

    private static void nombre(Row r, int colonne, BigDecimal valeur, CellStyle style) {
        var c = r.createCell(colonne);
        c.setCellValue(valeur == null ? 0 : valeur.doubleValue());
        c.setCellStyle(style);
    }

    private static final class Styles {
        private final CellStyle titre;
        private final CellStyle colonne;
        private final CellStyle montant;
        private final CellStyle nombre;
        private final CellStyle total;

        private Styles(XSSFWorkbook c) {
            Font gras = c.createFont();
            gras.setBold(true);
            Font grand = c.createFont();
            grand.setBold(true);
            grand.setFontHeightInPoints((short) 14);
            titre = c.createCellStyle();
            titre.setFont(grand);
            colonne = c.createCellStyle();
            colonne.setFont(gras);
            colonne.setWrapText(true);
            colonne.setFillForegroundColor(IndexedColors.LIGHT_GREEN.getIndex());
            colonne.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            montant = c.createCellStyle();
            montant.setDataFormat(c.createDataFormat().getFormat("#,##0"));
            nombre = c.createCellStyle();
            nombre.setDataFormat(c.createDataFormat().getFormat("0.#"));
            total = c.createCellStyle();
            total.setFont(gras);
            total.setDataFormat(c.createDataFormat().getFormat("#,##0"));
        }
    }
}
