package com.jumpy.tech.gestionstock.gestiondestock.importation;

import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.ClientAnchor;
import org.apache.poi.ss.usermodel.Comment;
import org.apache.poi.ss.usermodel.CreationHelper;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationConstraint;
import org.apache.poi.ss.usermodel.DataValidationConstraint.OperatorType;
import org.apache.poi.ss.usermodel.DataValidationHelper;
import org.apache.poi.ss.usermodel.Drawing;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IgnoredErrorType;
import org.apache.poi.ss.usermodel.PrintSetup;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Un modele d'import presentable : ce que le commercant ouvre avant de remplir son catalogue ou son
 * repertoire, et a quoi il juge le serieux du logiciel.
 *
 * Chaque feuille de donnees porte un bandeau (titre et consigne), des en-tetes figes et filtrables
 * — les obligatoires marques d'un « * » —, une bulle d'aide par colonne, des listes deroulantes et
 * des controles de saisie qui arretent la faute au moment ou on la tape plutot qu'a l'import. Une
 * feuille « Mode d'emploi » detaille chaque colonne.
 *
 * Le lecteur n'en depend pas : il retrouve les en-tetes par {@link EnTeteDeClasseur}, et un fichier
 * brut, sans bandeau ni mise en forme, reste accepte.
 */
public final class ModeleClasseur implements AutoCloseable {

    /** Titre, consigne, une ligne d'air, puis les en-tetes : la ligne 4 du tableur. */
    public static final int LIGNE_ENTETE = 3;

    /** Les lignes ou s'appliquent listes et controles : bien plus qu'un petit commerce n'en saisit. */
    private static final int LIGNES_PREPAREES = 5_000;

    private static final String FEUILLE_LISTES = "Listes";
    private static final String FEUILLE_MODE_D_EMPLOI = "Mode d'emploi";

    private static final byte[] VERT = {(byte) 0x1d, (byte) 0x6b, (byte) 0x43};
    private static final byte[] VERT_MOYEN = {(byte) 0x4f, (byte) 0x8f, (byte) 0x6c};
    private static final byte[] VERT_PALE = {(byte) 0xdd, (byte) 0xef, (byte) 0xe3};
    private static final byte[] JAUNE_PALE = {(byte) 0xff, (byte) 0xf8, (byte) 0xe1};
    private static final byte[] GRIS_TRAIT = {(byte) 0xd9, (byte) 0xdf, (byte) 0xd9};
    private static final byte[] GRIS_TEXTE = {(byte) 0x6b, (byte) 0x75, (byte) 0x70};
    private static final byte[] BLANC = {(byte) 0xff, (byte) 0xff, (byte) 0xff};

    /** Le format d'une colonne : il decide de l'alignement et de l'affichage de ce qu'on y tape. */
    public enum Format {
        /**
         * Texte, meme quand on y tape des chiffres : un code-barres ou un telephone saisi dans une
         * cellule « Standard » devient un nombre, perd ses zeros de tete ou passe en notation
         * scientifique.
         */
        TEXTE,
        /** Un prix : separateur de milliers et deux decimales. */
        MONTANT,
        /** Un pourcentage saisi en nombre : 19,25 pour 19,25 %. */
        TAUX,
        /** Une quantite, entiere ou non. */
        NOMBRE
    }

    /** Ce que le tableur verifie a la saisie. */
    public sealed interface Controle {
        /** Un texte libre, borne en longueur. */
        record Libre(int longueurMax) implements Controle {
        }

        /** Une valeur parmi une liste ; une liste ouverte propose sans imposer. */
        record Liste(List<String> valeurs, boolean stricte) implements Controle {
        }

        /** Un nombre, entre deux bornes facultatives ; {@code minimumExclu} pour « plus de 1 ». */
        record Nombre(Double minimum, Double maximum, boolean minimumExclu) implements Controle {
        }

        /** Une adresse de courriel : au moins un « @ ». */
        record Courriel() implements Controle {
        }
    }

    /**
     * Une colonne du modele.
     *
     * @param entete        le libelle lisible ; sa cle ({@link EnTeteDeClasseur#cle}) doit etre celle
     *                      qu'attend le lecteur
     * @param formatAttendu ce que dit le mode d'emploi : « Nombre entre 0 et 100 »
     * @param exemple       une valeur typique, pour le mode d'emploi
     * @param aide          la bulle de l'en-tete et l'invite de saisie, 255 caracteres au plus
     */
    public record Colonne(String entete, boolean obligatoire, Format format, int largeur,
                          String formatAttendu, String exemple, String aide, Controle controle) {
    }

    private final XSSFWorkbook classeur = new XSSFWorkbook();
    private final Styles styles = new Styles(classeur);
    private final Map<String, List<Colonne>> feuilles = new LinkedHashMap<>();
    private XSSFSheet listes;
    private int colonnesDeListes;

    public ModeleClasseur(String titreDuDocument) {
        classeur.getProperties().getCoreProperties().setTitle(titreDuDocument);
    }

    // --- les feuilles de donnees --------------------------------------------------------------

    /**
     * Une feuille a remplir. Les exemples, sur fond jaune, sont des lignes comme les autres : ils
     * s'importent si on les laisse, et la consigne le dit.
     */
    public void feuille(String nom, String titre, String consigne, List<Colonne> colonnes, List<List<Object>> exemples) {
        XSSFSheet feuille = classeur.createSheet(nom);
        feuille.setTabColor(new XSSFColor(VERT, null));
        int largeur = colonnes.size();

        bandeau(feuille, titre, consigne, largeur);

        Row entete = feuille.createRow(LIGNE_ENTETE);
        entete.setHeightInPoints(32);
        Drawing<?> dessin = feuille.createDrawingPatriarch();
        CreationHelper aide = classeur.getCreationHelper();
        for (int c = 0; c < largeur; c++) {
            Colonne colonne = colonnes.get(c);
            Cell cellule = entete.createCell(c);
            cellule.setCellValue(colonne.entete() + (colonne.obligatoire() ? " *" : ""));
            cellule.setCellStyle(colonne.obligatoire() ? styles.enteteObligatoire : styles.enteteFacultatif);
            cellule.setCellComment(bulle(dessin, aide, c, colonne.aide()));
            feuille.setColumnWidth(c, colonne.largeur() * 256 + 200);
            feuille.setDefaultColumnStyle(c, styles.corps.get(colonne.format()));
        }

        for (int i = 0; i < exemples.size(); i++) {
            Row ligne = feuille.createRow(LIGNE_ENTETE + 1 + i);
            List<Object> valeurs = exemples.get(i);
            for (int c = 0; c < largeur; c++) {
                Cell cellule = ligne.createCell(c);
                cellule.setCellStyle(styles.exemple.get(colonnes.get(c).format()));
                Object valeur = c < valeurs.size() ? valeurs.get(c) : null;
                if (valeur instanceof Number nombre) {
                    cellule.setCellValue(nombre.doubleValue());
                } else if (valeur != null && !valeur.toString().isEmpty()) {
                    cellule.setCellValue(valeur.toString());
                }
            }
        }

        int debut = LIGNE_ENTETE + 1;
        int fin = debut + LIGNES_PREPAREES - 1;
        for (int c = 0; c < largeur; c++) {
            Colonne colonne = colonnes.get(c);
            controle(feuille, c, colonne, debut, fin);
            if (colonne.format() == Format.TEXTE) {
                // Le triangle vert « nombre stocke en texte » : c'est voulu, il n'a rien a signaler.
                feuille.addIgnoredErrors(new CellRangeAddress(debut, fin, c, c), IgnoredErrorType.NUMBER_STORED_AS_TEXT);
            }
        }

        feuille.createFreezePane(0, LIGNE_ENTETE + 1);
        feuille.setAutoFilter(new CellRangeAddress(LIGNE_ENTETE, LIGNE_ENTETE, 0, largeur - 1));
        impression(feuille, true);
        feuille.setRepeatingRows(new CellRangeAddress(LIGNE_ENTETE, LIGNE_ENTETE, -1, -1));
        feuilles.put(nom, colonnes);
    }

    private void bandeau(XSSFSheet feuille, String titre, String consigne, int largeur) {
        Row ligneTitre = feuille.createRow(0);
        ligneTitre.setHeightInPoints(30);
        Row ligneConsigne = feuille.createRow(1);
        ligneConsigne.setHeightInPoints(44);
        Row air = feuille.createRow(2);
        air.setHeightInPoints(8);
        for (int c = 0; c < largeur; c++) {
            ligneTitre.createCell(c).setCellStyle(styles.titre);
            ligneConsigne.createCell(c).setCellStyle(styles.consigne);
            air.createCell(c).setCellStyle(styles.neutre);
        }
        ligneTitre.getCell(0).setCellValue(titre);
        ligneConsigne.getCell(0).setCellValue(consigne);
        if (largeur > 1) {
            feuille.addMergedRegion(new CellRangeAddress(0, 0, 0, largeur - 1));
            feuille.addMergedRegion(new CellRangeAddress(1, 1, 0, largeur - 1));
        }
    }

    private Comment bulle(Drawing<?> dessin, CreationHelper aide, int colonne, String texte) {
        ClientAnchor ancre = aide.createClientAnchor();
        ancre.setCol1(colonne);
        ancre.setCol2(colonne + 3);
        ancre.setRow1(LIGNE_ENTETE);
        ancre.setRow2(LIGNE_ENTETE + 6);
        Comment bulle = dessin.createCellComment(ancre);
        bulle.setString(aide.createRichTextString(texte));
        bulle.setAuthor("Modèle d'import");
        return bulle;
    }

    /** La liste deroulante ou le controle de la colonne, avec son invite et son message d'erreur. */
    private void controle(XSSFSheet feuille, int c, Colonne colonne, int debut, int fin) {
        DataValidationHelper aide = feuille.getDataValidationHelper();
        DataValidationConstraint contrainte;
        String erreur;
        int gravite = DataValidation.ErrorStyle.STOP;
        boolean deroulante = false;

        Controle demande = colonne.controle();
        if (demande instanceof Controle.Libre libre) {
            contrainte = aide.createTextLengthConstraint(
                    OperatorType.LESS_OR_EQUAL, String.valueOf(libre.longueurMax()), null);
            erreur = "Au plus " + libre.longueurMax() + " caractères.";
        } else if (demande instanceof Controle.Liste liste) {
            if (liste.valeurs().isEmpty()) {
                return;
            }
            contrainte = aide.createFormulaListConstraint(plage(liste.valeurs()));
            deroulante = true;
            if (liste.stricte()) {
                erreur = "Choisissez une valeur de la liste : " + String.join(", ", liste.valeurs()) + ".";
            } else {
                erreur = "Cette valeur n'est pas encore dans la liste : elle sera créée à l'import.";
                gravite = DataValidation.ErrorStyle.INFO;
            }
        } else if (demande instanceof Controle.Nombre nombre && nombre.minimum() != null) {
            if (nombre.maximum() != null) {
                contrainte = aide.createDecimalConstraint(OperatorType.BETWEEN,
                        nombre(nombre.minimum()), nombre(nombre.maximum()));
                erreur = "Un nombre entre " + nombre(nombre.minimum()) + " et " + nombre(nombre.maximum()) + ".";
            } else if (nombre.minimumExclu()) {
                contrainte = aide.createDecimalConstraint(OperatorType.GREATER_THAN, nombre(nombre.minimum()), null);
                erreur = "Un nombre supérieur à " + nombre(nombre.minimum()) + ".";
            } else {
                contrainte = aide.createDecimalConstraint(OperatorType.GREATER_OR_EQUAL, nombre(nombre.minimum()), null);
                erreur = "Un nombre supérieur ou égal à " + nombre(nombre.minimum()) + ".";
            }
        } else if (demande instanceof Controle.Courriel) {
            String premiere = CellReference.convertNumToColString(c) + (debut + 1);
            contrainte = aide.createCustomConstraint("ISNUMBER(SEARCH(\"@\"," + premiere + "))");
            erreur = "Une adresse de la forme nom@domaine.cm.";
        } else {
            return;
        }

        DataValidation validation = aide.createValidation(contrainte, new CellRangeAddressList(debut, fin, c, c));
        // Excel refuse d'ouvrir — « contenu illisible » — un titre de plus de 32 caracteres ou un
        // message de plus de 255.
        validation.createPromptBox(borne(colonne.entete(), 32), borne(colonne.aide(), 255));
        validation.setShowPromptBox(true);
        validation.createErrorBox(borne(colonne.entete(), 32), borne(erreur, 255));
        validation.setShowErrorBox(true);
        validation.setErrorStyle(gravite);
        validation.setEmptyCellAllowed(true);
        if (deroulante) {
            // Contre-intuitif mais etabli : sous XSSF, c'est « true » qui affiche la fleche.
            validation.setSuppressDropDownArrow(true);
        }
        feuille.addValidationData(validation);
    }

    /**
     * Les valeurs d'une liste, posees dans une feuille masquee : une liste ecrite dans le controle
     * lui-meme est bornee a 255 caracteres, ce que depassent vite les categories d'un magasin.
     */
    private String plage(List<String> valeurs) {
        if (listes == null) {
            listes = classeur.createSheet(FEUILLE_LISTES);
            classeur.setSheetHidden(classeur.getSheetIndex(listes), true);
        }
        int colonne = colonnesDeListes++;
        int lignes = Math.min(valeurs.size(), SpreadsheetVersion.EXCEL2007.getMaxRows());
        for (int i = 0; i < lignes; i++) {
            Row ligne = listes.getRow(i) == null ? listes.createRow(i) : listes.getRow(i);
            ligne.createCell(colonne).setCellValue(valeurs.get(i));
        }
        String lettre = CellReference.convertNumToColString(colonne);
        return FEUILLE_LISTES + "!$" + lettre + "$1:$" + lettre + "$" + lignes;
    }

    // --- le mode d'emploi ---------------------------------------------------------------------

    /** Les etapes, puis chaque feuille colonne par colonne, puis ce qu'il est bon de savoir. */
    public void modeDEmploi(String titre, List<String> etapes, List<String> bonASavoir) {
        XSSFSheet feuille = classeur.createSheet(FEUILLE_MODE_D_EMPLOI);
        feuille.setTabColor(new XSSFColor(GRIS_TEXTE, null));
        feuille.setDisplayGridlines(false);
        int[] largeurs = {26, 13, 30, 22, 70};
        for (int c = 0; c < largeurs.length; c++) {
            feuille.setColumnWidth(c, largeurs[c] * 256 + 200);
        }
        int derniere = largeurs.length - 1;
        int total = 0;
        for (int l : largeurs) {
            total += l;
        }

        int ligne = 0;
        Row ligneTitre = feuille.createRow(ligne++);
        ligneTitre.setHeightInPoints(30);
        texte(ligneTitre, 0, titre, styles.titre);
        feuille.addMergedRegion(new CellRangeAddress(0, 0, 0, derniere));
        ligne++;

        ligne = bloc(feuille, ligne, "Comment faire", derniere);
        for (int i = 0; i < etapes.size(); i++) {
            ligne = paragraphe(feuille, ligne, (i + 1) + ".  " + etapes.get(i), derniere, total);
        }
        ligne++;

        for (Map.Entry<String, List<Colonne>> entree : feuilles.entrySet()) {
            ligne = bloc(feuille, ligne, "Feuille « " + entree.getKey() + " »", derniere);
            Row titres = feuille.createRow(ligne++);
            titres.setHeightInPoints(22);
            String[] libelles = {"Colonne", "Obligatoire", "Format attendu", "Exemple", "À savoir"};
            for (int c = 0; c < libelles.length; c++) {
                texte(titres, c, libelles[c], styles.enteteObligatoire);
            }
            for (Colonne colonne : entree.getValue()) {
                Row r = feuille.createRow(ligne++);
                texte(r, 0, colonne.entete(), styles.tableauFort);
                texte(r, 1, colonne.obligatoire() ? "Oui" : "Non",
                        colonne.obligatoire() ? styles.tableauOui : styles.tableauCentre);
                texte(r, 2, colonne.formatAttendu(), styles.tableau);
                texte(r, 3, colonne.exemple(), styles.tableau);
                texte(r, 4, colonne.aide(), styles.tableau);
                r.setHeightInPoints(15 * Math.max(1, lignesNecessaires(colonne.aide(), largeurs[4])));
            }
            ligne++;
        }

        if (!bonASavoir.isEmpty()) {
            ligne = bloc(feuille, ligne, "Bon à savoir", derniere);
            for (String point : bonASavoir) {
                ligne = paragraphe(feuille, ligne, "•  " + point, derniere, total);
            }
        }
        impression(feuille, false);
    }

    private int bloc(XSSFSheet feuille, int ligne, String titre, int derniere) {
        Row r = feuille.createRow(ligne);
        r.setHeightInPoints(22);
        texte(r, 0, titre, styles.bloc);
        feuille.addMergedRegion(new CellRangeAddress(ligne, ligne, 0, derniere));
        return ligne + 1;
    }

    private int paragraphe(XSSFSheet feuille, int ligne, String texte, int derniere, int largeur) {
        Row r = feuille.createRow(ligne);
        texte(r, 0, texte, styles.paragraphe);
        feuille.addMergedRegion(new CellRangeAddress(ligne, ligne, 0, derniere));
        // Une cellule fusionnee ne s'agrandit pas seule : la hauteur est estimee.
        r.setHeightInPoints(15 * Math.max(1, lignesNecessaires(texte, largeur)));
        return ligne + 1;
    }

    private static int lignesNecessaires(String texte, int caracteres) {
        return texte == null ? 1 : (int) Math.ceil(texte.length() / (double) Math.max(1, caracteres - 4));
    }

    // --- la sortie ----------------------------------------------------------------------------

    public byte[] octets() throws IOException {
        classeur.setActiveSheet(0);
        classeur.setSelectedTab(0);
        try (ByteArrayOutputStream sortie = new ByteArrayOutputStream()) {
            classeur.write(sortie);
            return sortie.toByteArray();
        }
    }

    @Override
    public void close() throws IOException {
        classeur.close();
    }

    // --- outils -------------------------------------------------------------------------------

    private static void impression(Sheet feuille, boolean paysage) {
        PrintSetup mise = feuille.getPrintSetup();
        mise.setPaperSize(PrintSetup.A4_PAPERSIZE);
        mise.setLandscape(paysage);
        mise.setFitWidth((short) 1);
        mise.setFitHeight((short) 0);
        feuille.setFitToPage(true);
        feuille.setHorizontallyCenter(true);
        feuille.getFooter().setRight("Page &P / &N");
    }

    private static void texte(Row ligne, int c, String valeur, CellStyle style) {
        Cell cellule = ligne.createCell(c);
        cellule.setCellValue(valeur == null ? "" : valeur);
        cellule.setCellStyle(style);
    }

    /** « 0 », « 100 », « 1 » : la borne telle qu'on l'ecrit, sans « .0 ». */
    private static String nombre(Double valeur) {
        return valeur == Math.rint(valeur) ? String.valueOf(valeur.longValue()) : String.valueOf(valeur);
    }

    private static String borne(String texte, int longueur) {
        if (texte == null) {
            return "";
        }
        return texte.length() <= longueur ? texte : texte.substring(0, longueur - 1) + "…";
    }

    /** Les styles, crees une fois : un classeur en a un nombre limite. */
    private static final class Styles {
        final CellStyle titre, consigne, neutre, enteteObligatoire, enteteFacultatif, bloc, paragraphe,
                tableau, tableauFort, tableauCentre, tableauOui;
        final Map<Format, CellStyle> corps = new EnumMap<>(Format.class);
        final Map<Format, CellStyle> exemple = new EnumMap<>(Format.class);

        Styles(XSSFWorkbook c) {
            titre = style(c, police(c, 16, true, false, VERT), null);
            consigne = style(c, police(c, 10, false, true, GRIS_TEXTE), null);
            consigne.setWrapText(true);
            consigne.setVerticalAlignment(VerticalAlignment.TOP);
            neutre = style(c, police(c, 10, false, false, null), null);

            enteteObligatoire = entete(c, VERT);
            enteteFacultatif = entete(c, VERT_MOYEN);

            bloc = style(c, police(c, 12, true, false, VERT), null);
            bloc.setBorderBottom(BorderStyle.MEDIUM);
            ((XSSFCellStyle) bloc).setBottomBorderColor(new XSSFColor(VERT, null));
            paragraphe = style(c, police(c, 10, false, false, null), null);
            paragraphe.setWrapText(true);
            paragraphe.setVerticalAlignment(VerticalAlignment.TOP);

            tableau = trait(style(c, police(c, 10, false, false, null), null));
            tableau.setWrapText(true);
            tableau.setVerticalAlignment(VerticalAlignment.TOP);
            tableauFort = trait(style(c, police(c, 10, true, false, null), null));
            tableauFort.setVerticalAlignment(VerticalAlignment.TOP);
            tableauCentre = trait(style(c, police(c, 10, false, false, null), null));
            tableauCentre.setAlignment(HorizontalAlignment.CENTER);
            tableauCentre.setVerticalAlignment(VerticalAlignment.TOP);
            tableauOui = trait(style(c, police(c, 10, true, false, VERT), VERT_PALE));
            tableauOui.setAlignment(HorizontalAlignment.CENTER);
            tableauOui.setVerticalAlignment(VerticalAlignment.TOP);

            XSSFFont normale = police(c, 10, false, false, null);
            XSSFFont exempleP = police(c, 10, false, true, GRIS_TEXTE);
            for (Format format : Format.values()) {
                short motif = c.createDataFormat().getFormat(switch (format) {
                    case TEXTE -> "@";
                    case MONTANT -> "#,##0.00";
                    case TAUX -> "0.00";
                    case NOMBRE -> "General";
                });
                CellStyle s = trait(style(c, normale, null));
                s.setDataFormat(motif);
                corps.put(format, s);
                CellStyle e = trait(style(c, exempleP, JAUNE_PALE));
                e.setDataFormat(motif);
                exemple.put(format, e);
            }
        }

        private static CellStyle entete(XSSFWorkbook c, byte[] fond) {
            CellStyle s = style(c, police(c, 10, true, false, BLANC), fond);
            s.setWrapText(true);
            s.setAlignment(HorizontalAlignment.CENTER);
            s.setBorderRight(BorderStyle.THIN);
            ((XSSFCellStyle) s).setRightBorderColor(new XSSFColor(BLANC, null));
            return s;
        }

        private static XSSFFont police(XSSFWorkbook c, int taille, boolean gras, boolean italique, byte[] couleur) {
            XSSFFont police = c.createFont();
            police.setFontName("Calibri");
            police.setFontHeightInPoints((short) taille);
            police.setBold(gras);
            police.setItalic(italique);
            if (couleur != null) {
                police.setColor(new XSSFColor(couleur, null));
            }
            return police;
        }

        private static CellStyle style(XSSFWorkbook c, XSSFFont police, byte[] fond) {
            XSSFCellStyle style = c.createCellStyle();
            style.setFont(police);
            style.setVerticalAlignment(VerticalAlignment.CENTER);
            if (fond != null) {
                style.setFillForegroundColor(new XSSFColor(fond, null));
                style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            }
            return style;
        }

        /** Un filet discret sous chaque ligne : on suit la ligne sans que la grille crie. */
        private static CellStyle trait(CellStyle style) {
            style.setBorderBottom(BorderStyle.THIN);
            ((XSSFCellStyle) style).setBottomBorderColor(new XSSFColor(GRIS_TRAIT, null));
            return style;
        }
    }
}
