package com.jumpy.tech.gestionstock.gestiondestock.service.Impl;

import com.jumpy.tech.gestionstock.gestiondestock.conditionnement.CodeEan;
import com.jumpy.tech.gestionstock.gestiondestock.config.security.Cloisonnement;
import com.jumpy.tech.gestionstock.gestiondestock.dto.ArticleDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.MvtStkDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.RapportImportDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.RapportImportDto.LigneRefuseeDto;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Article;
import com.jumpy.tech.gestionstock.gestiondestock.entities.MotifMvtStk;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Category;
import com.jumpy.tech.gestionstock.gestiondestock.entities.CodeBarres;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Conditionnement;
import com.jumpy.tech.gestionstock.gestiondestock.entities.TypeCodeBarres;
import com.jumpy.tech.gestionstock.gestiondestock.entities.UniteMesure;
import com.jumpy.tech.gestionstock.gestiondestock.exception.ErrorCodes;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import com.jumpy.tech.gestionstock.gestiondestock.importation.EnTeteDeClasseur;
import com.jumpy.tech.gestionstock.gestiondestock.importation.ModeleClasseur;
import com.jumpy.tech.gestionstock.gestiondestock.importation.ModeleClasseur.Colonne;
import com.jumpy.tech.gestionstock.gestiondestock.importation.ModeleClasseur.Controle;
import com.jumpy.tech.gestionstock.gestiondestock.importation.ModeleClasseur.Format;
import com.jumpy.tech.gestionstock.gestiondestock.repository.ArticleRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.CategoryRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.CodeBarresRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.ConditionnementRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.MvtStkRepository;
import com.jumpy.tech.gestionstock.gestiondestock.service.ImportArticleService;
import com.jumpy.tech.gestionstock.gestiondestock.service.MvtStkService;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Voir {@link ImportArticleService}. */
@Service
@Slf4j
public class ImportArticleServiceImpl implements ImportArticleService {

    /**
     * Les colonnes du modele, dans l'ordre.
     *
     * Imposees, et c'est ce qui permet de refuser un fichier proprement plutot que de deviner ce
     * que le commercant a voulu mettre dans sa troisieme colonne. Un ecran de correspondance
     * viendra si les premiers abonnes butent dessus.
     */
    private static final List<String> COLONNES =
            List.of("code", "designation", "prix_ht", "taux_tva", "seuil_alerte", "categorie");

    private static final int CODE = 0;
    private static final int DESIGNATION = 1;
    private static final int PRIX_HT = 2;
    private static final int TAUX_TVA = 3;
    private static final int SEUIL = 4;
    private static final int CATEGORIE = 5;

    /*
     * Les colonnes facultatives, apres les six imposees, reconnues a leur en-tete et non a leur
     * rang : un fichier fait avant l'une d'elles reste accepte tel quel, et l'ordre entre elles est
     * libre.
     */

    /** L'unite de base. Absente, les articles nouveaux sont a la piece et les autres gardent la leur. */
    private static final String COLONNE_UNITE = "unite";

    /**
     * La quantite en rayon le jour ou le magasin s'installe.
     *
     * Initiale au sens strict : elle n'entre que sur un article qui n'a encore jamais bouge. Un
     * catalogue reimporte des mois plus tard, avec sa vieille colonne de stock, ne doit pas ecraser
     * ce que les ventes et les livraisons ont fait depuis — c'est le role de l'inventaire.
     */
    private static final String COLONNE_STOCK = "stock_initial";

    /**
     * Le prix d'achat HT : le cout de l'article tant qu'aucune commande fournisseur ne l'a fait
     * entrer, donc la valeur de son stock initial et sa marge des la premiere vente. Une cellule
     * vide ne l'efface pas : un vieux fichier reimporte ne fait pas perdre ce qu'on a saisi depuis.
     */
    private static final String COLONNE_PRIX_ACHAT = "prix_achat_ht";

    /** Ou se trouvent les colonnes facultatives dans ce fichier ; {@code null} : absente. */
    private record Facultatives(Integer unite, Integer stock, Integer prixAchat) {
    }

    /**
     * La seconde feuille, facultative elle aussi : les conditionnements des articles, un par ligne.
     * Sans prix, le conditionnement ne sert qu'a l'achat — la palette qu'on recoit et ne vend pas.
     */
    private static final String FEUILLE_CONDITIONNEMENTS = "conditionnements";
    private static final List<String> COLONNES_CONDITIONNEMENTS =
            List.of("code_article", "libelle", "contenance", "prix_ht", "code_barres");

    /** Au-dela, ce n'est plus le catalogue d'un petit commerce mais un fichier envoye par erreur. */
    private static final int LIGNES_MAX = 10_000;

    private final ArticleRepository articleRepository;
    private final CategoryRepository categoryRepository;
    private final Cloisonnement cloisonnement;
    private final ConditionnementRepository conditionnementRepository;
    private final CodeBarresRepository codeBarresRepository;
    private final MvtStkRepository mvtStkRepository;
    private final MvtStkService mvtStkService;

    public ImportArticleServiceImpl(ArticleRepository articleRepository,
                                    CategoryRepository categoryRepository,
                                    Cloisonnement cloisonnement,
                                    ConditionnementRepository conditionnementRepository,
                                    CodeBarresRepository codeBarresRepository,
                                    MvtStkRepository mvtStkRepository,
                                    MvtStkService mvtStkService) {
        this.mvtStkRepository = mvtStkRepository;
        this.mvtStkService = mvtStkService;
        this.conditionnementRepository = conditionnementRepository;
        this.codeBarresRepository = codeBarresRepository;
        this.articleRepository = articleRepository;
        this.categoryRepository = categoryRepository;
        this.cloisonnement = cloisonnement;
    }

    @Override
    @Transactional
    public RapportImportDto importer(MultipartFile fichier, boolean simulation) {
        Long entreprise = entrepriseOuRefus();
        if (fichier == null || fichier.isEmpty()) {
            throw new InvalidEntityException("Aucun fichier n'a été reçu", ErrorCodes.IMPORT_NOT_VALID);
        }

        try (InputStream flux = fichier.getInputStream();
             Workbook classeur = WorkbookFactory.create(flux)) {

            Sheet feuille = classeur.getSheetAt(0);
            FormulaEvaluator calcul = classeur.getCreationHelper().createFormulaEvaluator();
            Row entete = verifierEntete(feuille, calcul);
            Facultatives facultatives = facultatives(entete, calcul);

            Map<String, UniteMesure> importes = new HashMap<>();
            RapportImportDto articles = parcourir(feuille, entete.getRowNum() + 1, calcul, entreprise, simulation,
                    facultatives, importes);

            Sheet conditionnements = feuilleConditionnements(classeur);
            if (conditionnements == null) {
                return articles;
            }
            return parcourirConditionnements(conditionnements, calcul, entreprise, simulation, importes, articles);

        } catch (IOException | RuntimeException echec) {
            if (echec instanceof InvalidEntityException connue) {
                throw connue;
            }
            // Un classeur corrompu, chiffre, ou un fichier qui n'en est pas un : le message de la
            // bibliotheque ne dit rien a un commercant, mais il aide au support.
            log.warn("Classeur illisible a l'import : {}", echec.getMessage());
            throw new InvalidEntityException(
                    "Ce fichier n'a pas pu être lu. Attendu : un classeur Excel (.xlsx) au format du modèle.",
                    ErrorCodes.IMPORT_NOT_VALID);
        }
    }

    /**
     * L'entreprise du compte, sans laquelle l'import n'a pas de destination.
     *
     * Un super-administrateur n'appartient a aucune maison : importer sous son compte poserait des
     * articles que le cloisonnement ne rattacherait a personne, et qu'aucun commercant ne verrait.
     */
    private Long entrepriseOuRefus() {
        Long entreprise = cloisonnement.entrepriseCourante();
        if (entreprise == null) {
            throw new InvalidEntityException(
                    "Ce compte n'est rattaché à aucune entreprise : il n'y a pas de catalogue où importer",
                    ErrorCodes.IMPORT_NOT_VALID);
        }
        return entreprise;
    }

    /**
     * Le fichier porte-t-il bien les colonnes du modele ?
     *
     * Verifie avant d'examiner la moindre ligne : un fichier aux mauvaises colonnes produirait
     * mille refus identiques, ce qui cache la seule chose a corriger — le fichier n'est pas le bon.
     *
     * L'en-tete est cherche sous le bandeau du modele, et reconnu a la cle de ses libelles :
     * « Prix HT * » comme « prix_ht ».
     */
    private Row verifierEntete(Sheet feuille, FormulaEvaluator calcul) {
        Row entete = EnTeteDeClasseur.trouver(feuille, cellule -> texte(cellule, calcul), COLONNES.get(0));
        if (entete == null) {
            throw new InvalidEntityException("Le fichier est vide", ErrorCodes.IMPORT_NOT_VALID);
        }

        List<String> lues = new ArrayList<>();
        for (int colonne = 0; colonne < COLONNES.size(); colonne++) {
            lues.add(EnTeteDeClasseur.cle(texte(entete.getCell(colonne), calcul)));
        }
        if (!lues.equals(COLONNES)) {
            throw new InvalidEntityException(
                    "Les colonnes du fichier ne sont pas celles du modèle. Attendu : "
                            + String.join(", ", COLONNES) + ". Lu : " + String.join(", ", lues),
                    ErrorCodes.IMPORT_NOT_VALID);
        }
        return entete;
    }

    /**
     * Les articles du fichier, ecrits ou simules. `importes` recoit le code et l'unite de chaque
     * ligne acceptee : la feuille des conditionnements s'y refere, y compris en simulation, ou les
     * articles nouveaux ne sont pas encore en base.
     */
    private RapportImportDto parcourir(Sheet feuille, int premiere, FormulaEvaluator calcul,
                                       Long entreprise, boolean simulation, Facultatives facultatives,
                                       Map<String, UniteMesure> importes) {
        List<LigneRefuseeDto> refusees = new ArrayList<>();
        List<LigneRefuseeDto> avertissements = new ArrayList<>();
        int stocksInitiaux = 0;
        // Les codes deja vus dans CE fichier, avec la ligne ou ils sont apparus. Deux lignes du
        // meme code, ce sont deux verites pour un seul article : on ne choisit pas a la place du
        // commercant.
        Map<String, Integer> dejaVus = new HashMap<>();
        int lues = 0;
        int creees = 0;
        int modifiees = 0;

        for (int index = premiere; index <= feuille.getLastRowNum(); index++) {
            Row ligne = feuille.getRow(index);
            if (vide(ligne, calcul)) {
                // Un tableur laisse derriere lui des lignes vides qu'on n'a pas saisies : les
                // compter comme refusees noierait les vraies erreurs.
                continue;
            }
            int numero = index + 1; // ce que le commercant lit dans la marge de son tableur
            lues++;
            if (lues > LIGNES_MAX) {
                throw new InvalidEntityException(
                        "Le fichier dépasse " + LIGNES_MAX + " lignes", ErrorCodes.IMPORT_NOT_VALID);
            }

            String code = texte(ligne.getCell(CODE), calcul);
            String refus = raisonDeRefus(ligne, calcul, code, dejaVus, numero);
            String saisieUnite = lire(ligne, facultatives.unite(), calcul);
            UniteMesure unite = saisieUnite.isEmpty() ? null : unite(saisieUnite);
            if (refus == null && !saisieUnite.isEmpty() && unite == null) {
                refus = "Unité inconnue : « " + saisieUnite + " ». Attendu : pièce, kg, litre, mètre, m2 ou m3";
            }
            String saisieStock = lire(ligne, facultatives.stock(), calcul);
            BigDecimal stock = saisieStock.isEmpty() ? null : decimal(ligne.getCell(facultatives.stock()), calcul);
            if (refus == null && !saisieStock.isEmpty()) {
                if (stock == null) {
                    refus = "Stock initial illisible : « " + saisieStock + " »";
                } else if (stock.signum() < 0) {
                    refus = "Stock initial négatif";
                }
            }
            String saisieAchat = lire(ligne, facultatives.prixAchat(), calcul);
            BigDecimal prixAchat = saisieAchat.isEmpty() ? null
                    : decimal(ligne.getCell(facultatives.prixAchat()), calcul);
            if (refus == null && !saisieAchat.isEmpty()) {
                if (prixAchat == null) {
                    refus = "Prix d'achat HT illisible : « " + saisieAchat + " »";
                } else if (prixAchat.signum() < 0) {
                    refus = "Prix d'achat HT négatif";
                }
            }
            if (refus != null) {
                refusees.add(new LigneRefuseeDto(numero, code.isEmpty() ? null : code, refus));
                continue;
            }

            Optional<Article> existant =
                    articleRepository.findArticleByCodeArticleAndIdEntreprise(code, entreprise);
            // Sans unite dans le fichier, celle de l'article reste : un reimport ne remet pas le
            // riz a la piece.
            UniteMesure retenue = unite != null ? unite
                    : existant.map(Article::getUniteBase).orElse(UniteMesure.PIECE);
            if (stock != null && !retenue.isFractionnable() && stock.stripTrailingZeros().scale() > 0) {
                refusees.add(new LigneRefuseeDto(numero, code,
                        "L'article se compte à la pièce : le stock initial est un nombre entier"));
                continue;
            }
            dejaVus.put(code, numero);
            importes.put(code, retenue);
            if (existant.isPresent()) {
                modifiees++;
            } else {
                creees++;
            }

            // Le stock n'entre que sur un article qui n'a jamais bouge ; sur les autres, la ligne
            // passe quand meme — son prix ou sa designation restent a jour — et le rapport dit
            // pourquoi sa quantite est laissee de cote.
            boolean poserLeStock = stock != null && stock.signum() > 0;
            if (poserLeStock && existant.isPresent() && mvtStkRepository.existsByArticlesId(existant.get().getId())) {
                avertissements.add(new LigneRefuseeDto(numero, code,
                        "Stock initial ignoré : l'article a déjà des mouvements de stock. "
                                + "Corrigez sa quantité par un inventaire"));
                poserLeStock = false;
            }
            if (poserLeStock) {
                stocksInitiaux++;
            }
            // Pas un refus : une promotion d'appel se vend a perte, et c'est un choix. Mais c'est
            // aussi la faute de frappe la plus couteuse d'un catalogue — un zero de trop au prix
            // d'achat, ou de moins au prix de vente.
            BigDecimal prixVente = decimal(ligne.getCell(PRIX_HT), calcul);
            if (prixAchat != null && prixAchat.compareTo(prixVente) > 0) {
                avertissements.add(new LigneRefuseeDto(numero, code,
                        "Prix d'achat HT supérieur au prix de vente HT : l'article se vendra à perte"));
            }

            if (!simulation) {
                Article cible = existant.orElseGet(Article::new);
                if (prixAchat != null) {
                    cible.setPrixAchatHt(prixAchat);
                }
                Article ecrit = ecrire(cible, ligne, calcul, code, entreprise, retenue);
                if (poserLeStock) {
                    poserLeStockInitial(ecrit, stock);
                }
            }
        }

        RapportImportDto rapport = new RapportImportDto(simulation, lues, creees, modifiees,
                List.copyOf(refusees), 0, stocksInitiaux, List.copyOf(avertissements));
        log.info("Import du catalogue de l'entreprise {} : {}", entreprise, rapport);
        return rapport;
    }

    /** Les colonnes facultatives presentes apres les six imposees, a leur rang dans ce fichier. */
    private Facultatives facultatives(Row entete, FormulaEvaluator calcul) {
        Map<String, Integer> rangs = new HashMap<>();
        for (int colonne = COLONNES.size(); colonne < Math.max(entete.getLastCellNum(), 0); colonne++) {
            rangs.putIfAbsent(EnTeteDeClasseur.cle(texte(entete.getCell(colonne), calcul)), colonne);
        }
        return new Facultatives(rangs.get(COLONNE_UNITE), rangs.get(COLONNE_STOCK), rangs.get(COLONNE_PRIX_ACHAT));
    }

    /** Le texte d'une colonne facultative ; vide quand le fichier ne la porte pas. */
    private String lire(Row ligne, Integer colonne, FormulaEvaluator calcul) {
        return colonne == null ? "" : texte(ligne.getCell(colonne), calcul);
    }

    /** Ce qui empeche d'ecrire cette ligne, ou {@code null} si rien ne s'y oppose. */
    private String raisonDeRefus(Row ligne, FormulaEvaluator calcul, String code,
                                 Map<String, Integer> dejaVus, int numero) {
        if (code.isEmpty()) {
            return "Code absent : c'est lui qui identifie l'article et que lit la douchette";
        }
        Integer premiere = dejaVus.get(code);
        if (premiere != null) {
            return "Ce code apparaît déjà ligne " + premiere + " du fichier";
        }
        if (texte(ligne.getCell(DESIGNATION), calcul).isEmpty()) {
            return "Désignation absente";
        }

        BigDecimal prix = decimal(ligne.getCell(PRIX_HT), calcul);
        if (prix == null) {
            return "Prix HT absent ou illisible";
        }
        if (prix.signum() < 0) {
            return "Prix HT négatif";
        }

        BigDecimal taux = decimal(ligne.getCell(TAUX_TVA), calcul);
        if (taux != null && (taux.signum() < 0 || taux.compareTo(BigDecimal.valueOf(100)) > 0)) {
            return "Taux de TVA hors de 0 à 100";
        }

        BigDecimal seuil = decimal(ligne.getCell(SEUIL), calcul);
        if (seuil != null && seuil.signum() < 0) {
            return "Seuil d'alerte négatif";
        }
        // La cellule porte quelque chose qui n'est pas un nombre : mieux vaut le dire que de
        // l'ignorer en silence et rendre un seuil vide sans raison apparente.
        if (seuil == null && !texte(ligne.getCell(SEUIL), calcul).isEmpty()) {
            return "Seuil d'alerte illisible";
        }
        if (taux == null && !texte(ligne.getCell(TAUX_TVA), calcul).isEmpty()) {
            return "Taux de TVA illisible";
        }
        return null;
    }

    private Article ecrire(Article article, Row ligne, FormulaEvaluator calcul,
                        String code, Long entreprise, UniteMesure unite) {
        BigDecimal prix = decimal(ligne.getCell(PRIX_HT), calcul);
        BigDecimal taux = decimal(ligne.getCell(TAUX_TVA), calcul);

        article.setCodeArticle(code);
        article.setDesignation(texte(ligne.getCell(DESIGNATION), calcul));
        article.setPrixUnitaire(prix);
        article.setTauxTva(taux);
        // Commodite d'affichage, recalculee a chaque import : la facture, elle, fige son propre
        // taux a l'emission et ne lit pas celui-ci.
        article.setPrixUnitTTC(taux == null ? null
                : prix.multiply(BigDecimal.ONE.add(taux.movePointLeft(2))).setScale(2, RoundingMode.HALF_UP));
        article.setSeuilAlerte(decimal(ligne.getCell(SEUIL), calcul));
        article.setIdEntreprise(entreprise);
        article.setUniteBase(unite);

        String categorie = texte(ligne.getCell(CATEGORIE), calcul);
        article.setCategory(categorie.isEmpty() ? null : categorie(categorie, entreprise));

        return articleRepository.save(article);
    }

    /**
     * Une entree au motif « stock initial », par le service des mouvements : elle entre dans le
     * site actif — le principal a defaut —, sans lot, comme toute entree dont on ignore l'origine.
     */
    private void poserLeStockInitial(Article article, BigDecimal quantite) {
        mvtStkService.entreeStock(MvtStkDto.builder()
                .article(ArticleDto.builder().Id(article.getId()).build())
                .quantite(quantite)
                .motif(MotifMvtStk.STOCK_INITIAL)
                .build());
    }

    /**
     * La categorie portant ce code, creee si elle n'existe pas.
     *
     * Exiger qu'elle existe d'abord obligerait le commercant a saisir ses categories a la main
     * avant de pouvoir importer — c'est-a-dire a buter sur le mur que cet import doit abattre.
     */
    private Category categorie(String code, Long entreprise) {
        return categoryRepository.findCategoriesByCodeCatAndIdEntreprise(code, entreprise)
                .orElseGet(() -> {
                    Category nouvelle = new Category();
                    nouvelle.setCodeCat(code);
                    nouvelle.setDesignation(code);
                    nouvelle.setIdEntreprise(entreprise);
                    return categoryRepository.save(nouvelle);
                });
    }

    /** « pièce », « kg », « Litres », « m² » : ce qu'on ecrit dans un tableur pour dire une unite. */
    private UniteMesure unite(String saisie) {
        String u = sansAccentNiCasse(saisie).replace("²", "2").replace("³", "3").replace(".", "");
        return switch (u) {
            case "piece", "pieces", "pc", "pcs", "u", "unite", "unites" -> UniteMesure.PIECE;
            case "kg", "kilo", "kilos", "kilogramme", "kilogrammes" -> UniteMesure.KG;
            case "l", "litre", "litres" -> UniteMesure.LITRE;
            case "m", "metre", "metres", "ml" -> UniteMesure.METRE;
            case "m2", "metre_carre", "metres_carres" -> UniteMesure.M2;
            case "m3", "metre_cube", "metres_cubes" -> UniteMesure.M3;
            default -> {
                try {
                    yield UniteMesure.valueOf(u.toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException inconnue) {
                    yield null;
                }
            }
        };
    }

    // --- la feuille des conditionnements ------------------------------------------------------

    private Sheet feuilleConditionnements(Workbook classeur) {
        for (int i = 1; i < classeur.getNumberOfSheets(); i++) {
            if (FEUILLE_CONDITIONNEMENTS.equals(EnTeteDeClasseur.cle(classeur.getSheetName(i)))) {
                return classeur.getSheetAt(i);
            }
        }
        return null;
    }

    /**
     * Les conditionnements, une fois les articles ecrits : chacun se rattache a un article du
     * fichier ou du catalogue, par son code.
     *
     * Les regles sont celles de la fiche article, verifiees ici avant toute ecriture : une ligne
     * fausse est refusee et dite dans le rapport, sans annuler les autres — et sans annuler non
     * plus l'import des articles, qui est deja juste.
     *
     * Un conditionnement se reconnait a son libelle : reimporter le fichier corrige la contenance
     * ou le prix du « Carton de 24 » au lieu d'en creer un second.
     */
    private RapportImportDto parcourirConditionnements(Sheet feuille, FormulaEvaluator calcul, Long entreprise,
                                                       boolean simulation, Map<String, UniteMesure> importes,
                                                       RapportImportDto articles) {
        Row entete = EnTeteDeClasseur.trouver(feuille, cellule -> texte(cellule, calcul),
                COLONNES_CONDITIONNEMENTS.get(0));
        if (entete == null) {
            // Une feuille Conditionnements laissee vide : rien a ajouter aux articles.
            return articles;
        }
        List<String> lues = new ArrayList<>();
        for (int colonne = 0; colonne < COLONNES_CONDITIONNEMENTS.size(); colonne++) {
            lues.add(EnTeteDeClasseur.cle(texte(entete.getCell(colonne), calcul)));
        }
        if (!lues.equals(COLONNES_CONDITIONNEMENTS)) {
            throw new InvalidEntityException(
                    "Les colonnes de la feuille Conditionnements ne sont pas celles du modèle. Attendu : "
                            + String.join(", ", COLONNES_CONDITIONNEMENTS) + ". Lu : " + String.join(", ", lues),
                    ErrorCodes.IMPORT_NOT_VALID);
        }

        List<LigneRefuseeDto> refusees = new ArrayList<>(articles.refusees());
        Set<String> codesVus = new java.util.HashSet<>();
        Set<String> libellesVus = new java.util.HashSet<>();
        int ecrits = 0;
        for (int index = entete.getRowNum() + 1; index <= feuille.getLastRowNum(); index++) {
            Row ligne = feuille.getRow(index);
            if (videSur(ligne, calcul, COLONNES_CONDITIONNEMENTS.size())) {
                continue;
            }
            int numero = index + 1;
            String codeArticle = texte(ligne.getCell(0), calcul);
            String libelle = texte(ligne.getCell(1), calcul);
            BigDecimal contenance = decimal(ligne.getCell(2), calcul);
            BigDecimal prix = decimal(ligne.getCell(3), calcul);
            String codeBarres = texte(ligne.getCell(4), calcul).replaceAll("\\s", "");

            Optional<Article> article = articleRepository.findArticleByCodeArticleAndIdEntreprise(codeArticle, entreprise);
            UniteMesure unite = importes.containsKey(codeArticle) ? importes.get(codeArticle)
                    : article.map(Article::getUniteBase).orElse(null);

            String refus = null;
            if (codeArticle.isEmpty()) {
                refus = "Code de l'article absent";
            } else if (unite == null) {
                refus = "Aucun article ne porte le code " + codeArticle;
            } else if (libelle.isEmpty() || libelle.length() > 60) {
                refus = "Libellé absent ou de plus de 60 caractères";
            } else if (!libellesVus.add(codeArticle + "|" + libelle.toLowerCase(Locale.ROOT))) {
                refus = "Ce conditionnement apparaît deux fois pour l'article " + codeArticle;
            } else if (contenance == null || contenance.signum() <= 0) {
                refus = "Contenance absente ou nulle";
            } else if (contenance.compareTo(BigDecimal.ONE) == 0) {
                refus = "Un conditionnement contient plus d'une unité";
            } else if (!unite.isFractionnable() && contenance.stripTrailingZeros().scale() > 0) {
                refus = "L'article se compte à la pièce : la contenance est un nombre entier";
            } else if (prix == null && !texte(ligne.getCell(3), calcul).isEmpty()) {
                refus = "Prix HT illisible";
            } else if (prix != null && prix.signum() < 0) {
                refus = "Prix HT négatif";
            } else if (!codeBarres.isEmpty()) {
                refus = raisonDeRefusDuCode(codeBarres, codeArticle, entreprise, codesVus);
            }
            if (refus != null) {
                refusees.add(new LigneRefuseeDto(numero, codeArticle.isEmpty() ? null : codeArticle,
                        "Feuille Conditionnements : " + refus));
                continue;
            }
            ecrits++;
            if (!simulation) {
                // Les articles du fichier sont ecrits : celui-ci est donc en base, cree ou non par cet import.
                Article cible = article.orElseGet(() -> articleRepository
                        .findArticleByCodeArticleAndIdEntreprise(codeArticle, entreprise).orElseThrow());
                ecrireConditionnement(cible, libelle, contenance, prix, codeBarres);
            }
        }
        return articles.avecConditionnements(List.copyOf(refusees), ecrits);
    }

    /** Le code-barres d'une ligne : bien forme, et libre dans le magasin comme dans le fichier. */
    private String raisonDeRefusDuCode(String code, String codeArticle, Long entreprise, Set<String> codesVus) {
        if (code.length() > 64) {
            return "Code-barres de plus de 64 caractères";
        }
        TypeCodeBarres type = CodeEan.deviner(code);
        if (type == TypeCodeBarres.CODE128 && code.chars().allMatch(Character::isDigit)
                && List.of(8, 12, 13, 14).contains(code.length())) {
            return "Le code-barres " + code + " a une clé de contrôle fausse";
        }
        if (!codesVus.add(code)) {
            return "Le code-barres " + code + " apparaît deux fois dans la feuille";
        }
        Optional<CodeBarres> pris = codeBarresRepository.findByCodeAndIdEntreprise(code, entreprise);
        if (pris.isPresent() && !codeArticle.equals(pris.get().getArticle().getCodeArticle())) {
            return "Le code-barres " + code + " est déjà celui de l'article " + pris.get().getArticle().getDesignation();
        }
        Optional<Article> homonyme = articleRepository.findArticleByCodeArticleAndIdEntreprise(code, entreprise);
        if (homonyme.isPresent() && !codeArticle.equals(homonyme.get().getCodeArticle())) {
            return "Le code-barres " + code + " est le code de l'article " + homonyme.get().getDesignation();
        }
        return null;
    }

    private void ecrireConditionnement(Article article, String libelle, BigDecimal contenance, BigDecimal prix,
                                       String codeBarres) {
        Conditionnement conditionnement = conditionnementRepository
                .findAllByArticleIdOrderByQuantiteUnitesAsc(article.getId()).stream()
                .filter(Conditionnement::isActif)
                .filter(c -> c.getLibelle().equalsIgnoreCase(libelle))
                .findFirst()
                .orElseGet(() -> {
                    Conditionnement neuf = new Conditionnement();
                    neuf.setArticle(article);
                    neuf.setIdEntreprise(article.getIdEntreprise());
                    neuf.setLibelle(libelle);
                    return neuf;
                });
        conditionnement.setQuantiteUnites(contenance);
        conditionnement.setPrixVenteHt(prix);
        conditionnement.setVendable(prix != null);
        conditionnement.setAchetable(true);
        Conditionnement enregistre = conditionnementRepository.save(conditionnement);

        if (!codeBarres.isEmpty() && codeBarresRepository
                .findByCodeAndIdEntreprise(codeBarres, article.getIdEntreprise()).isEmpty()) {
            CodeBarres code = new CodeBarres();
            code.setArticle(article);
            code.setConditionnement(enregistre);
            code.setIdEntreprise(article.getIdEntreprise());
            code.setCode(codeBarres);
            code.setType(CodeEan.deviner(codeBarres));
            codeBarresRepository.save(code);
        }
    }

    // --- lecture des cellules -----------------------------------------------------------------

    /**
     * Le contenu d'une cellule, en texte.
     *
     * Le piege est le code-barres : saisi dans un tableur, « 3017620422003 » devient un nombre,
     * et une lecture naive rend « 3.01762E+12 ». Un code ainsi tronque ne se scanne plus, et rien
     * a l'ecran ne dit pourquoi. Les entiers sont donc rendus sans notation scientifique.
     */
    private String texte(Cell cellule, FormulaEvaluator calcul) {
        if (cellule == null) {
            return "";
        }
        CellType type = cellule.getCellType() == CellType.FORMULA
                ? calcul.evaluateFormulaCell(cellule)
                : cellule.getCellType();
        return switch (type) {
            case STRING -> cellule.getStringCellValue().trim();
            case NUMERIC -> nombreEnTexte(cellule.getNumericCellValue());
            case BOOLEAN -> String.valueOf(cellule.getBooleanCellValue());
            default -> "";
        };
    }

    private String nombreEnTexte(double valeur) {
        BigDecimal exact = BigDecimal.valueOf(valeur);
        return exact.stripTrailingZeros().scale() <= 0
                ? exact.toBigInteger().toString()
                : exact.stripTrailingZeros().toPlainString();
    }

    /**
     * Un nombre, qu'il ait ete saisi comme tel ou comme texte.
     *
     * « 1 500,50 » est ce que tape quelqu'un qui compte en francais, et son tableur le laisse
     * parfois en texte. Le refuser reviendrait a refuser la moitie des fichiers pour une virgule.
     */
    private BigDecimal decimal(Cell cellule, FormulaEvaluator calcul) {
        if (cellule == null) {
            return null;
        }
        CellType type = cellule.getCellType() == CellType.FORMULA
                ? calcul.evaluateFormulaCell(cellule)
                : cellule.getCellType();
        if (type == CellType.NUMERIC) {
            return BigDecimal.valueOf(cellule.getNumericCellValue());
        }
        String brut = texte(cellule, calcul)
                .replace(" ", "")
                .replace(" ", "")
                .replace(',', '.');
        if (brut.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(brut);
        } catch (NumberFormatException illisible) {
            return null;
        }
    }

    private boolean vide(Row ligne, FormulaEvaluator calcul) {
        return videSur(ligne, calcul, COLONNES.size());
    }

    private boolean videSur(Row ligne, FormulaEvaluator calcul, int colonnes) {
        if (ligne == null) {
            return true;
        }
        for (int colonne = 0; colonne < colonnes; colonne++) {
            if (!texte(ligne.getCell(colonne), calcul).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** « Prix_HT », « prix ht » et « PRIX_HT » designent la meme colonne. */
    private String sansAccentNiCasse(String valeur) {
        String sansAccent = Normalizer.normalize(valeur, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return sansAccent.toLowerCase(Locale.ROOT).trim().replace(' ', '_');
    }

    // --- le modele ----------------------------------------------------------------------------

    /** Les unites telles que la liste deroulante les propose ; {@link #unite} les relit toutes. */
    private static final List<String> UNITES = List.of("pièce", "kg", "litre", "mètre", "m2", "m3");

    @Override
    public byte[] modele() {
        try (ModeleClasseur modele = new ModeleClasseur("Modèle d'import du catalogue")) {

            // Les categories du magasin, proposees sans etre imposees : une nouvelle sera creee.
            Long entreprise = cloisonnement.entrepriseCourante();
            List<String> categories = entreprise == null ? List.of()
                    : categoryRepository.findAllByIdEntreprise(entreprise).stream()
                    .map(Category::getCodeCat)
                    .filter(code -> code != null && !code.isBlank())
                    .distinct()
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .toList();

            // Les six premieres dans l'ordre qu'exige le lecteur ; les suivantes, il les reconnait a leur nom.
            modele.feuille("Articles", "Catalogue des articles",
                    "Une ligne par article, à partir de la ligne 5. Les colonnes marquées * sont obligatoires ; "
                            + "survolez un en-tête pour son aide. Les lignes sur fond jaune sont des exemples : "
                            + "remplacez-les ou supprimez-les, sinon elles seront importées. "
                            + "Ne modifiez ni l'ordre ni les en-têtes des colonnes.",
                    List.of(
                            new Colonne("Code", true, Format.TEXTE, 18, "Texte, 64 caractères au plus",
                                    "3017620422003",
                                    "Identifie l'article : c'est le code que lit la douchette, donc le code-barres s'il "
                                            + "y en a un. Réimporter un code existant met l'article à jour.",
                                    new Controle.Libre(64)),
                            new Colonne("Désignation", true, Format.TEXTE, 36, "Texte",
                                    "Sac de ciment 50 kg",
                                    "Le nom de l'article tel qu'il apparaît sur les tickets et les factures.",
                                    new Controle.Libre(255)),
                            new Colonne("Prix HT", true, Format.MONTANT, 14, "Nombre ≥ 0",
                                    "4 650",
                                    "Prix de vente unitaire hors taxes, dans la devise du commerce. "
                                            + "Une virgule pour les décimales.",
                                    new Controle.Nombre(0d, null, false)),
                            new Colonne("Taux de TVA (%)", false, Format.TAUX, 12, "Nombre entre 0 et 100",
                                    "19,25",
                                    "En pourcentage : 19,25 pour 19,25 %. Laissez vide si l'article n'est pas soumis à la TVA.",
                                    new Controle.Nombre(0d, 100d, false)),
                            new Colonne("Seuil d'alerte", false, Format.NOMBRE, 12, "Nombre ≥ 0",
                                    "10",
                                    "Sous ce stock, l'article est signalé à réapprovisionner. Vide : pas d'alerte.",
                                    new Controle.Nombre(0d, null, false)),
                            new Colonne("Catégorie", false, Format.TEXTE, 18, "Texte (liste ou nouvelle)",
                                    "CIMENT",
                                    "Choisissez une catégorie existante dans la liste, ou tapez-en une nouvelle : "
                                            + "elle sera créée à l'import.",
                                    new Controle.Liste(categories, false)),
                            new Colonne("Unité", false, Format.TEXTE, 11, "Liste : " + String.join(", ", UNITES),
                                    "pièce",
                                    "L'unité de vente et de stock. Vide : pièce pour un article nouveau, inchangée "
                                            + "pour un article existant.",
                                    new Controle.Liste(UNITES, true)),
                            new Colonne("Prix d'achat HT", false, Format.MONTANT, 14, "Nombre ≥ 0",
                                    "3 900",
                                    "Ce que l'article vous coûte hors taxes, par unité. Il valorise votre stock et "
                                            + "calcule vos marges tant qu'aucune commande fournisseur n'est reçue. "
                                            + "Vide : la valeur déjà saisie est conservée.",
                                    new Controle.Nombre(0d, null, false)),
                            new Colonne("Stock initial", false, Format.NOMBRE, 12, "Nombre ≥ 0, dans l'unité",
                                    "120",
                                    "La quantité en rayon aujourd'hui, dans l'unité de l'article. Prise en compte "
                                            + "seulement pour un article sans aucun mouvement de stock. Vide : aucun stock posé.",
                                    new Controle.Nombre(0d, null, false))),
                    List.of(List.of("3017620422003", "Sac de ciment 50 kg", 4650, 19.25, 10, "CIMENT", "pièce", 3900, 120)));

            // La vente en gros : la palette du meme sac, son prix et le code imprime dessus.
            modele.feuille("Conditionnements", "Conditionnements (facultatif)",
                    "Les cartons, sacs et palettes de vos articles, un par ligne. Laissez la feuille vide si vous "
                            + "vendez tout à l'unité. Le code article renvoie à la feuille Articles ou au catalogue "
                            + "existant. Les lignes sur fond jaune sont des exemples.",
                    List.of(
                            new Colonne("Code article", true, Format.TEXTE, 18, "Texte",
                                    "3017620422003",
                                    "Le code de l'article contenu, tel qu'il figure dans la feuille Articles ou dans le catalogue.",
                                    new Controle.Libre(64)),
                            new Colonne("Libellé", true, Format.TEXTE, 26, "Texte, 60 caractères au plus",
                                    "Palette de 40 sacs",
                                    "Le nom du conditionnement. Réimporter le même libellé pour le même article le met à jour.",
                                    new Controle.Libre(60)),
                            new Colonne("Contenance", true, Format.NOMBRE, 12, "Nombre > 0, autre que 1",
                                    "40",
                                    "Combien d'unités de l'article il contient (0,5 pour un sachet de 500 g d'un article "
                                            + "au kilo). Nombre entier pour un article à la pièce.",
                                    new Controle.Nombre(0d, null, true)),
                            new Colonne("Prix HT", false, Format.MONTANT, 14, "Nombre ≥ 0",
                                    "180 000",
                                    "Prix de vente du conditionnement entier. Vide : il ne sert qu'à l'achat et n'est pas vendu tel quel.",
                                    new Controle.Nombre(0d, null, false)),
                            new Colonne("Code-barres", false, Format.TEXTE, 18, "EAN-8, EAN-13 ou autre",
                                    "3017620422010",
                                    "Le code imprimé sur le carton ou la palette, pour le scanner en caisse ou à la réception.",
                                    new Controle.Libre(64))),
                    List.of(List.of("3017620422003", "Palette de 40 sacs", 40, 180000, "")));

            modele.modeDEmploi("Importer votre catalogue — mode d'emploi",
                    List.of(
                            "Remplissez la feuille « Articles » : une ligne par article, à partir de la ligne 5, sous les en-têtes verts.",
                            "Si vous vendez aussi par carton, sac ou palette, remplissez la feuille « Conditionnements » ; sinon, laissez-la vide.",
                            "Supprimez ou remplacez les lignes d'exemple sur fond jaune.",
                            "Enregistrez le fichier au format Excel (.xlsx), puis déposez-le dans l'écran d'import.",
                            "Vérifiez le compte rendu affiché : rien n'est enregistré tant que vous n'avez pas cliqué sur « Importer »."),
                    List.of(
                            "Un article déjà présent est reconnu par son code : le réimporter le met à jour au lieu de le créer deux fois.",
                            "Le prix d'achat HT sert de coût à l'article jusqu'à sa première commande fournisseur "
                                    + "reçue ; ensuite, c'est le coût moyen de vos achats qui compte. Un prix d'achat "
                                    + "supérieur au prix de vente est signalé, sans bloquer la ligne.",
                            "Le stock initial entre dans le site actif, une seule fois : pour un article qui a déjà "
                                    + "des mouvements (ventes, livraisons, import précédent), il est ignoré et signalé. "
                                    + "Corrigez alors la quantité par un inventaire.",
                            "Une ligne en erreur est signalée avec son numéro et la raison ; les autres lignes sont importées normalement.",
                            "Les codes et codes-barres sont en format texte : tapez-les tels quels, sans apostrophe ni espace.",
                            "Le fichier peut compter jusqu'à " + LIGNES_MAX + " articles.",
                            "Ne renommez pas les feuilles et ne changez ni l'ordre ni le nom des colonnes."));

            return modele.octets();
        } catch (IOException echec) {
            throw new InvalidEntityException("Le modèle n'a pas pu être produit",
                    ErrorCodes.IMPORT_NOT_VALID);
        }
    }
}
