package com.jumpy.tech.gestionstock.gestiondestock.service.Impl;

import com.jumpy.tech.gestionstock.gestiondestock.conditionnement.CodeEan;
import com.jumpy.tech.gestionstock.gestiondestock.config.security.Cloisonnement;
import com.jumpy.tech.gestionstock.gestiondestock.dto.ApercuClasseurDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.ArticleDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.CorrespondanceImportDto;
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
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellReference;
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
     * Ou lire chaque champ dans la feuille : le rang de sa colonne, {@code null} quand le fichier
     * ne le porte pas — la cellule est alors lue comme vide. Le modele en donne une, la
     * correspondance choisie a l'ecran une autre ; la lecture des lignes est la meme.
     */
    private record Colonnes(Integer code, int designation, int prixHt, Integer tauxTva, Integer seuil,
                            Integer categorie, Integer unite, Integer stock, Integer prixAchat) {

        /** Les colonnes qui font qu'une ligne compte : vides toutes, c'est une ligne laissee par le tableur. */
        List<Integer> principales() {
            return java.util.stream.Stream.of(code, designation, prixHt, tauxTva, seuil, categorie)
                    .filter(java.util.Objects::nonNull)
                    .toList();
        }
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
        return importer(fichier, simulation, null);
    }

    @Override
    @Transactional
    public RapportImportDto importer(MultipartFile fichier, boolean simulation, CorrespondanceImportDto correspondance) {
        Long entreprise = entrepriseOuRefus();
        if (fichier == null || fichier.isEmpty()) {
            throw new InvalidEntityException("Aucun fichier n'a été reçu", ErrorCodes.IMPORT_NOT_VALID);
        }

        try (InputStream flux = fichier.getInputStream();
             Workbook classeur = WorkbookFactory.create(flux)) {

            FormulaEvaluator calcul = classeur.getCreationHelper().createFormulaEvaluator();
            if (correspondance != null) {
                Sheet feuille = feuille(classeur, correspondance.feuille());
                int premiere = premiereLigneDeDonnees(feuille, correspondance.ligneEntete());
                Colonnes colonnes = colonnes(correspondance.colonnes());
                CodesAttribues codes = colonnes.code() == null ? new CodesAttribues(entreprise) : null;
                Map<String, UniteMesure> importes = new HashMap<>();
                RapportImportDto articles = parcourir(feuille, premiere, calcul, entreprise, simulation,
                        colonnes, codes, importes);

                // Un modele dont on a retouche un en-tete arrive ici avec sa feuille
                // Conditionnements : la laisser de cote sans le dire ferait perdre les cartons.
                Sheet conditionnements = feuilleConditionnements(classeur, feuille);
                if (conditionnements == null || sansDonnees(conditionnements, calcul)) {
                    return articles;
                }
                // Lue si elle peut l'etre ; sinon dite, et jamais bloquante : les articles, justes,
                // entrent quand meme. Refuser tout le fichier pour la seconde feuille d'un classeur
                // qui n'a pas suivi le modele serait punir le cas que cet ecran doit accueillir.
                String probleme = codes != null
                        ? "sans colonne de code, ses lignes ne peuvent pas désigner les articles. "
                                + "Indiquez la colonne du code pour l'importer"
                        : !conditionnementsAuModele(conditionnements, calcul)
                                ? "ses colonnes ne sont pas celles du modèle (" + String.join(", ", COLONNES_CONDITIONNEMENTS)
                                        + "). Corrigez-les pour importer les conditionnements"
                                : null;
                if (probleme == null) {
                    return parcourirConditionnements(conditionnements, calcul, entreprise, simulation, importes, articles);
                }
                // Ligne 0 : le message porte sur une feuille, pas sur une ligne de la feuille des articles.
                return articles.avecAvertissement(new LigneRefuseeDto(0, null, "Feuille Conditionnements ignorée : " + probleme));
            }

            Sheet feuille = classeur.getSheetAt(0);
            Row entete = verifierEntete(feuille, calcul);
            Facultatives facultatives = facultatives(entete, calcul);
            Colonnes colonnes = new Colonnes(CODE, DESIGNATION, PRIX_HT, TAUX_TVA, SEUIL, CATEGORIE,
                    facultatives.unite(), facultatives.stock(), facultatives.prixAchat());

            Map<String, UniteMesure> importes = new HashMap<>();
            RapportImportDto articles = parcourir(feuille, entete.getRowNum() + 1, calcul, entreprise, simulation,
                    colonnes, null, importes);

            Sheet conditionnements = feuilleConditionnements(classeur, feuille);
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
                                       Long entreprise, boolean simulation, Colonnes colonnes,
                                       CodesAttribues codes, Map<String, UniteMesure> importes) {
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
            if (vide(ligne, calcul, colonnes)) {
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

            // Sans colonne de code, la designation en tient lieu : le code est celui de l'article
            // deja au catalogue sous ce nom, ou un nouveau. Le meme fichier rejoue retrouve donc
            // les memes codes, et la simulation annonce ceux que l'ecriture posera. Un article
            // nouveau ne recoit le sien qu'une fois sa ligne acceptee : une ligne refusee, puis
            // corrigee, prend alors le code que le premier rapport n'avait annonce a personne.
            String designationLue = codes == null ? null : texte(cellule(ligne, colonnes.designation()), calcul);
            String code = codes == null
                    ? texte(cellule(ligne, colonnes.code()), calcul)
                    : codes.provisoire(designationLue);
            // Le code que le rapport montre pour cette ligne : aucun tant qu'il n'est pas sur — ni
            // pour un article nouveau, ni pour un nom que portent plusieurs articles du catalogue,
            // dont montrer l'un dirait qu'il a ete choisi.
            boolean ambigu = codes != null && codes.ambigu(designationLue);
            String codeAffiche = codes != null && (codes.estProvisoire(code) || ambigu) ? "" : code;
            String refus = raisonDeRefus(ligne, calcul, code, dejaVus, numero, colonnes, codes != null);
            if (refus == null && ambigu) {
                // Deux articles du catalogue repondent a ce nom : mettre a jour l'un plutot que
                // l'autre, ce serait choisir au hasard a la place du commercant.
                refus = "Plusieurs articles du catalogue portent cette désignation : "
                        + "ajoutez une colonne de code pour dire lequel mettre à jour";
            }
            String saisieUnite = lire(ligne, colonnes.unite(), calcul);
            UniteMesure unite = saisieUnite.isEmpty() ? null : unite(saisieUnite);
            if (refus == null && !saisieUnite.isEmpty() && unite == null) {
                refus = "Unité inconnue : « " + saisieUnite + " ». Attendu : pièce, kg, litre, mètre, m2 ou m3";
            }
            String saisieStock = lire(ligne, colonnes.stock(), calcul);
            BigDecimal stock = saisieStock.isEmpty() ? null : decimal(cellule(ligne, colonnes.stock()), calcul);
            if (refus == null && !saisieStock.isEmpty()) {
                if (stock == null) {
                    refus = "Stock initial illisible : « " + saisieStock + " »";
                } else if (stock.signum() < 0) {
                    refus = "Stock initial négatif";
                }
            }
            String saisieAchat = lire(ligne, colonnes.prixAchat(), calcul);
            BigDecimal prixAchat = saisieAchat.isEmpty() ? null
                    : decimal(cellule(ligne, colonnes.prixAchat()), calcul);
            if (refus == null && !saisieAchat.isEmpty()) {
                if (prixAchat == null) {
                    refus = "Prix d'achat HT illisible : « " + saisieAchat + " »";
                } else if (prixAchat.signum() < 0) {
                    refus = "Prix d'achat HT négatif";
                }
            }
            if (refus != null) {
                refusees.add(new LigneRefuseeDto(numero, codeAffiche.isEmpty() ? null : codeAffiche, refus));
                continue;
            }

            Optional<Article> existant = codes != null && codes.estProvisoire(code) ? Optional.empty()
                    : articleRepository.findArticleByCodeArticleAndIdEntreprise(code, entreprise);
            // Sans unite dans le fichier, celle de l'article reste : un reimport ne remet pas le
            // riz a la piece.
            UniteMesure retenue = unite != null ? unite
                    : existant.map(Article::getUniteBase).orElse(UniteMesure.PIECE);
            if (stock != null && !retenue.isFractionnable() && stock.stripTrailingZeros().scale() > 0) {
                refusees.add(new LigneRefuseeDto(numero, codeAffiche.isEmpty() ? null : codeAffiche,
                        "L'article se compte à la pièce : le stock initial est un nombre entier"));
                continue;
            }
            if (codes != null && codes.estProvisoire(code)) {
                code = codes.attribuer(designationLue);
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
            BigDecimal prixVente = decimal(cellule(ligne, colonnes.prixHt()), calcul);
            if (prixAchat != null && prixAchat.compareTo(prixVente) > 0) {
                avertissements.add(new LigneRefuseeDto(numero, code,
                        "Prix d'achat HT supérieur au prix de vente HT : l'article se vendra à perte"));
            }

            if (!simulation) {
                Article cible = existant.orElseGet(Article::new);
                if (prixAchat != null) {
                    cible.setPrixAchatHt(prixAchat);
                }
                Article ecrit = ecrire(cible, ligne, calcul, code, entreprise, retenue, colonnes);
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
        return texte(cellule(ligne, colonne), calcul);
    }

    /** La cellule d'une colonne, ou {@code null} quand le fichier n'a pas cette colonne. */
    private static Cell cellule(Row ligne, Integer colonne) {
        return colonne == null ? null : ligne.getCell(colonne);
    }

    /** Ce qui empeche d'ecrire cette ligne, ou {@code null} si rien ne s'y oppose. */
    private String raisonDeRefus(Row ligne, FormulaEvaluator calcul, String code,
                                 Map<String, Integer> dejaVus, int numero, Colonnes colonnes,
                                 boolean codesGeneres) {
        if (codesGeneres && code.isEmpty()) {
            return "Désignation absente";
        }
        if (code.isEmpty()) {
            return "Code absent : c'est lui qui identifie l'article et que lit la douchette";
        }
        Integer premiere = dejaVus.get(code);
        if (premiere != null) {
            return codesGeneres
                    ? "Cet article apparaît déjà ligne " + premiere + " du fichier, sous la même désignation"
                    : "Ce code apparaît déjà ligne " + premiere + " du fichier";
        }
        if (texte(cellule(ligne, colonnes.designation()), calcul).isEmpty()) {
            return "Désignation absente";
        }

        BigDecimal prix = decimal(cellule(ligne, colonnes.prixHt()), calcul);
        if (prix == null) {
            return "Prix HT absent ou illisible";
        }
        if (prix.signum() < 0) {
            return "Prix HT négatif";
        }

        BigDecimal taux = decimal(cellule(ligne, colonnes.tauxTva()), calcul);
        if (taux != null && (taux.signum() < 0 || taux.compareTo(BigDecimal.valueOf(100)) > 0)) {
            return "Taux de TVA hors de 0 à 100";
        }

        BigDecimal seuil = decimal(cellule(ligne, colonnes.seuil()), calcul);
        if (seuil != null && seuil.signum() < 0) {
            return "Seuil d'alerte négatif";
        }
        // La cellule porte quelque chose qui n'est pas un nombre : mieux vaut le dire que de
        // l'ignorer en silence et rendre un seuil vide sans raison apparente.
        if (seuil == null && !texte(cellule(ligne, colonnes.seuil()), calcul).isEmpty()) {
            return "Seuil d'alerte illisible";
        }
        if (taux == null && !texte(cellule(ligne, colonnes.tauxTva()), calcul).isEmpty()) {
            return "Taux de TVA illisible";
        }
        return null;
    }

    private Article ecrire(Article article, Row ligne, FormulaEvaluator calcul,
                        String code, Long entreprise, UniteMesure unite, Colonnes colonnes) {
        BigDecimal prix = decimal(cellule(ligne, colonnes.prixHt()), calcul);
        BigDecimal taux = decimal(cellule(ligne, colonnes.tauxTva()), calcul);

        article.setCodeArticle(code);
        // Une fiche tapee a la main garde ses doubles espaces et ses blancs en fin de nom :
        // « CAKES GROS  ». Les laisser, c'est un ticket mal aligne et une recherche qui rate.
        article.setDesignation(texte(cellule(ligne, colonnes.designation()), calcul).replaceAll("\\s+", " "));
        article.setPrixUnitaire(prix);
        article.setTauxTva(taux);
        // Commodite d'affichage, recalculee a chaque import : la facture, elle, fige son propre
        // taux a l'emission et ne lit pas celui-ci.
        article.setPrixUnitTTC(taux == null ? null
                : prix.multiply(BigDecimal.ONE.add(taux.movePointLeft(2))).setScale(2, RoundingMode.HALF_UP));
        article.setSeuilAlerte(decimal(cellule(ligne, colonnes.seuil()), calcul));
        article.setIdEntreprise(entreprise);
        article.setUniteBase(unite);

        String categorie = texte(cellule(ligne, colonnes.categorie()), calcul);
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

    // --- la correspondance des colonnes --------------------------------------------------------

    /** Au-dela, on ne cherche plus d'en-tete : ce sont deja des donnees. */
    private static final int LIGNES_D_EN_TETE = 10;

    /** Assez de valeurs pour reconnaitre une colonne, pas assez pour encombrer l'ecran. */
    private static final int EXEMPLES = 3;

    /**
     * Ce qu'on ecrit en tete d'une colonne pour dire chaque champ, cle par cle (voir
     * {@link EnTeteDeClasseur#cle}). L'ordre compte : la premiere cle trouvee l'emporte.
     *
     * Le stock commence par « stock physique » : dans une fiche de suivi, le « stock initial »
     * est celui du debut de la periode, et c'est le compte du jour qui doit entrer.
     */
    private static final Map<String, List<String>> SYNONYMES = Map.of(
            "code", List.of("code", "code_article", "reference", "ref", "code_barres", "ean", "sku"),
            "designation", List.of("designation", "designation_article", "libelle", "article", "produit",
                    "article_produit", "nom", "nom_article", "nom_produit", "description"),
            "prix_ht", List.of("prix_ht", "prix_vente_ht", "prix_vente", "prix_vente_unitaire", "pv",
                    "prix_unitaire", "prix"),
            "taux_tva", List.of("taux_tva", "tva"),
            "seuil_alerte", List.of("seuil_alerte", "stock_minimum", "stock_min", "seuil", "stock_alerte",
                    "stock_securite"),
            "categorie", List.of("categorie", "famille", "rayon", "groupe", "type"),
            "unite", List.of("unite", "unite_mesure", "unite_vente"),
            "stock_initial", List.of("stock_physique", "stock_actuel", "stock_initial", "stock",
                    "quantite", "qte", "quantite_stock"),
            "prix_achat_ht", List.of("prix_achat_ht", "prix_achat", "prix_achat_unitaire", "cout_achat",
                    "cout", "pa"));

    @Override
    public ApercuClasseurDto apercu(MultipartFile fichier, Integer rangFeuille, Integer ligneEntete) {
        entrepriseOuRefus();
        if (fichier == null || fichier.isEmpty()) {
            throw new InvalidEntityException("Aucun fichier n'a été reçu", ErrorCodes.IMPORT_NOT_VALID);
        }
        try (InputStream flux = fichier.getInputStream();
             Workbook classeur = WorkbookFactory.create(flux)) {

            FormulaEvaluator calcul = classeur.getCreationHelper().createFormulaEvaluator();
            List<String> feuilles = new ArrayList<>();
            for (int i = 0; i < classeur.getNumberOfSheets(); i++) {
                feuilles.add(classeur.getSheetName(i));
            }
            Sheet feuille = feuille(classeur, rangFeuille);
            int rang = classeur.getSheetIndex(feuille);
            boolean conforme = conforme(classeur.getSheetAt(0), calcul);

            Row entete = ligneEntete != null
                    ? feuille.getRow(premiereLigneDeDonnees(feuille, ligneEntete) - 1)
                    : enTeteProbable(feuille, calcul);
            if (entete == null) {
                return new ApercuClasseurDto(feuilles, rang, ligneEntete == null ? 0 : ligneEntete, 0,
                        List.of(), Map.of(), conforme, derniereLigne(feuille));
            }

            // Une colonne remplie sans titre, a droite du dernier en-tete, reste une colonne : sans
            // elle dans la liste, un prix saisi la ne pourrait pas etre choisi.
            int largeur = Math.max(entete.getLastCellNum(), 0);
            for (int index = entete.getRowNum() + 1; index <= feuille.getLastRowNum(); index++) {
                Row ligne = feuille.getRow(index);
                if (ligne != null) {
                    largeur = Math.max(largeur, ligne.getLastCellNum());
                }
            }
            List<List<String>> exemples = new ArrayList<>();
            for (int c = 0; c < largeur; c++) {
                exemples.add(new ArrayList<>());
            }
            int lignes = 0;
            for (int index = entete.getRowNum() + 1; index <= feuille.getLastRowNum(); index++) {
                Row ligne = feuille.getRow(index);
                if (ligne == null) {
                    continue;
                }
                boolean remplie = false;
                for (int c = 0; c < Math.max(ligne.getLastCellNum(), 0); c++) {
                    String valeur = exemple(ligne.getCell(c), calcul);
                    if (valeur.isEmpty()) {
                        continue;
                    }
                    remplie = true;
                    if (exemples.get(c).size() < EXEMPLES) {
                        exemples.get(c).add(valeur.length() > 40 ? valeur.substring(0, 40) + "…" : valeur);
                    }
                }
                if (remplie) {
                    lignes++;
                }
            }

            List<ApercuClasseurDto.ColonneLueDto> colonnes = new ArrayList<>();
            List<String> cles = new ArrayList<>();
            for (int c = 0; c < largeur; c++) {
                String libelle = texte(entete.getCell(c), calcul);
                cles.add(EnTeteDeClasseur.cle(libelle));
                if (libelle.isEmpty() && exemples.get(c).isEmpty()) {
                    continue;
                }
                String lettre = CellReference.convertNumToColString(c);
                colonnes.add(new ApercuClasseurDto.ColonneLueDto(c, lettre,
                        libelle.isEmpty() ? "Colonne " + lettre : libelle, List.copyOf(exemples.get(c))));
            }

            return new ApercuClasseurDto(feuilles, rang, entete.getRowNum() + 1, lignes,
                    List.copyOf(colonnes), proposition(cles), conforme, derniereLigne(feuille));

        } catch (IOException | RuntimeException echec) {
            if (echec instanceof InvalidEntityException connue) {
                throw connue;
            }
            log.warn("Classeur illisible a l'apercu : {}", echec.getMessage());
            throw new InvalidEntityException(
                    "Ce fichier n'a pas pu être lu. Attendu : un classeur Excel (.xlsx).",
                    ErrorCodes.IMPORT_NOT_VALID);
        }
    }

    /**
     * Une valeur telle que le commercant la reconnait : une date en date, et non le numero de
     * serie que le tableur range dans la cellule — « 46336 » ne dit a personne que c'est le 10 novembre.
     */
    private String exemple(Cell cellule, FormulaEvaluator calcul) {
        if (cellule != null && cellule.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cellule)) {
            return cellule.getLocalDateTimeCellValue().toLocalDate()
                    .format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        }
        return texte(cellule, calcul);
    }

    /** La derniere ligne de la feuille, numerotee comme dans le tableur ; 0 pour une feuille vide. */
    private static int derniereLigne(Sheet feuille) {
        return feuille.getPhysicalNumberOfRows() == 0 ? 0 : feuille.getLastRowNum() + 1;
    }

    /** Le classeur suit-il deja le modele ? C'est le test que fait l'import sans correspondance. */
    private boolean conforme(Sheet premiere, FormulaEvaluator calcul) {
        Row entete = EnTeteDeClasseur.trouver(premiere, cellule -> texte(cellule, calcul), COLONNES.get(0));
        if (entete == null) {
            return false;
        }
        for (int colonne = 0; colonne < COLONNES.size(); colonne++) {
            if (!COLONNES.get(colonne).equals(EnTeteDeClasseur.cle(texte(entete.getCell(colonne), calcul)))) {
                return false;
            }
        }
        return true;
    }

    /**
     * La ligne d'en-tete la plus probable, parmi les onze premieres lignes non vides.
     *
     * Chaque ligne recoit un score : +1 par texte, -1 par nombre — un nombre saisi en texte
     * (« 1 500 », « 10/11/2026 ») compte comme nombre —, et +2 par libelle qu'on sait lire comme
     * un champ (« Désignation », « Prix d'achat », « Stock minimum »…). Un bandeau de titre n'a
     * qu'un texte ; une ligne de donnees a ses prix et ses quantites, qui la font reculer ; l'en-tete
     * a ses titres, et les titres connus le distinguent meme quand certains sont chiffres
     * (contenances, annees). Le meilleur score l'emporte, le plus haut a egalite.
     *
     * Si aucune ligne n'a un score positif, on n'a rien reconnu : la ligne la plus remplie, comme
     * avant, plutot qu'un apercu sans colonnes. L'ecran la fait de toute facon confirmer.
     */
    private Row enTeteProbable(Sheet feuille, FormulaEvaluator calcul) {
        if (feuille.getPhysicalNumberOfRows() == 0) {
            return null;
        }
        Set<String> libellesConnus = new java.util.HashSet<>();
        SYNONYMES.values().forEach(libellesConnus::addAll);

        Row meilleure = null;
        int meilleurScore = 0;
        Row plusRemplie = null;
        int plusDeCellules = 0;
        // Les lignes vides ne comptent pas parmi les dix : des lignes seulement mises en forme en
        // haut de feuille ne doivent pas repousser l'en-tete hors d'atteinte.
        int examinees = 0;
        for (int index = feuille.getFirstRowNum(); index <= feuille.getLastRowNum()
                && examinees <= LIGNES_D_EN_TETE; index++) {
            Row ligne = feuille.getRow(index);
            if (ligne == null) {
                continue;
            }
            int score = 0;
            int remplies = 0;
            for (int c = 0; c < Math.max(ligne.getLastCellNum(), 0); c++) {
                Cell cellule = ligne.getCell(c);
                String valeur = texte(cellule, calcul);
                if (valeur.isEmpty()) {
                    continue;
                }
                remplies++;
                if (estUnNombre(cellule, calcul) || seLitCommeUnNombre(valeur)) {
                    score--;
                } else {
                    score += libellesConnus.contains(EnTeteDeClasseur.cle(valeur)) ? 3 : 1;
                }
            }
            if (remplies == 0) {
                continue;
            }
            examinees++;
            if (score > meilleurScore) {
                meilleurScore = score;
                meilleure = ligne;
            }
            if (remplies > plusDeCellules) {
                plusDeCellules = remplies;
                plusRemplie = ligne;
            }
        }
        return meilleure != null ? meilleure : plusRemplie;
    }

    /** « 1 500,50 », « -3 », « 10/11/2026 » : ce qu'un tableur laisse en texte et qui est un nombre ou une date. */
    private static boolean seLitCommeUnNombre(String valeur) {
        String brut = valeur.replace(" ", "").replace("\u00A0", "").replace("\u202F", "");
        return brut.matches("[-+]?\\d+([.,]\\d+)?%?")
                || brut.matches("\\d{1,4}[/.-]\\d{1,2}[/.-]\\d{1,4}");
    }

    private boolean estUnNombre(Cell cellule, FormulaEvaluator calcul) {
        if (cellule == null) {
            return false;
        }
        CellType type = cellule.getCellType() == CellType.FORMULA
                ? calcul.evaluateFormulaCell(cellule)
                : cellule.getCellType();
        return type == CellType.NUMERIC;
    }

    /**
     * Une feuille Conditionnements sans rien sous son en-tete : laissee vide, comme le modele la
     * remet. Un en-tete renomme ne la rend pas vide : l'en-tete n'etant pas reconnu, tout ce qui
     * suit la premiere ligne remplie compte, et la feuille est alors signalee, pas oubliee.
     */
    private boolean sansDonnees(Sheet feuille, FormulaEvaluator calcul) {
        Row entete = EnTeteDeClasseur.trouver(feuille, cellule -> texte(cellule, calcul),
                COLONNES_CONDITIONNEMENTS.get(0));
        if (entete == null) {
            return true;
        }
        for (int index = entete.getRowNum() + 1; index <= feuille.getLastRowNum(); index++) {
            Row ligne = feuille.getRow(index);
            if (ligne != null && !videSur(ligne, calcul, Math.max(ligne.getLastCellNum(), 0))) {
                return false;
            }
        }
        return true;
    }

    /** L'en-tete de la feuille Conditionnements est-il celui du modele ? C'est ce qu'exige sa lecture. */
    private boolean conditionnementsAuModele(Sheet feuille, FormulaEvaluator calcul) {
        Row entete = EnTeteDeClasseur.trouver(feuille, cellule -> texte(cellule, calcul),
                COLONNES_CONDITIONNEMENTS.get(0));
        if (entete == null) {
            return false;
        }
        for (int colonne = 0; colonne < COLONNES_CONDITIONNEMENTS.size(); colonne++) {
            if (!COLONNES_CONDITIONNEMENTS.get(colonne).equals(EnTeteDeClasseur.cle(texte(entete.getCell(colonne), calcul)))) {
                return false;
            }
        }
        return true;
    }

    /** Champ par champ, la premiere colonne dont l'en-tete dit ce champ ; une colonne ne sert qu'une fois. */
    private Map<String, Integer> proposition(List<String> cles) {
        Map<String, Integer> proposee = new java.util.LinkedHashMap<>();
        Set<Integer> prises = new java.util.HashSet<>();
        for (String champ : CorrespondanceImportDto.CHAMPS) {
            for (String synonyme : SYNONYMES.get(champ)) {
                int colonne = cles.indexOf(synonyme);
                if (colonne >= 0 && prises.add(colonne)) {
                    proposee.put(champ, colonne);
                    break;
                }
            }
        }
        return proposee;
    }

    private Sheet feuille(Workbook classeur, Integer rang) {
        int r = rang == null ? 0 : rang;
        if (r < 0 || r >= classeur.getNumberOfSheets()) {
            throw new InvalidEntityException("Ce classeur n'a pas de feuille n° " + (r + 1),
                    ErrorCodes.IMPORT_NOT_VALID);
        }
        return classeur.getSheetAt(r);
    }

    /** Le rang (a partir de zero) de la premiere ligne de donnees, juste sous l'en-tete indique. */
    private int premiereLigneDeDonnees(Sheet feuille, Integer ligneEntete) {
        if (ligneEntete == null || ligneEntete < 1 || ligneEntete > feuille.getLastRowNum() + 1) {
            throw new InvalidEntityException("Indiquez la ligne d'en-tête : un numéro de ligne de la feuille",
                    ErrorCodes.IMPORT_NOT_VALID);
        }
        return ligneEntete;
    }

    /**
     * La correspondance choisie a l'ecran, verifiee avant toute ligne : une colonne oubliee ou
     * donnee deux fois produirait des centaines de refus qui cachent la seule chose a corriger.
     */
    private Colonnes colonnes(Map<String, Integer> choisies) {
        Map<String, Integer> champs = choisies == null ? Map.of() : choisies;
        for (Map.Entry<String, Integer> champ : champs.entrySet()) {
            if (!CorrespondanceImportDto.CHAMPS.contains(champ.getKey())) {
                throw new InvalidEntityException("Champ inconnu dans la correspondance : " + champ.getKey(),
                        ErrorCodes.IMPORT_NOT_VALID);
            }
            if (champ.getValue() != null && (champ.getValue() < 0 || champ.getValue() > 16_383)) {
                throw new InvalidEntityException("Colonne hors de la feuille pour " + champ.getKey(),
                        ErrorCodes.IMPORT_NOT_VALID);
            }
        }
        Set<Integer> vues = new java.util.HashSet<>();
        for (Integer colonne : champs.values()) {
            if (colonne != null && !vues.add(colonne)) {
                throw new InvalidEntityException("La colonne " + CellReference.convertNumToColString(colonne)
                        + " est attribuée à deux champs : une colonne ne dit qu'une chose",
                        ErrorCodes.IMPORT_NOT_VALID);
            }
        }
        Integer designation = champs.get("designation");
        Integer prix = champs.get("prix_ht");
        if (designation == null) {
            throw new InvalidEntityException("Indiquez la colonne de la désignation", ErrorCodes.IMPORT_NOT_VALID);
        }
        if (prix == null) {
            throw new InvalidEntityException("Indiquez la colonne du prix de vente", ErrorCodes.IMPORT_NOT_VALID);
        }
        return new Colonnes(champs.get("code"), designation, prix, champs.get("taux_tva"), champs.get("seuil_alerte"),
                champs.get("categorie"), champs.get("unite"), champs.get("stock_initial"), champs.get("prix_achat_ht"));
    }

    /**
     * Les codes d'un fichier qui n'en porte pas.
     *
     * Un article deja au catalogue garde le sien, retrouve par sa designation — accents, casse et
     * espaces mis a part. Un nouveau recoit le suivant de la serie « ART-00001 », apres le plus
     * grand deja pris. Tout est decide avant d'ecrire, a partir du catalogue : la simulation et
     * l'import annoncent donc les memes codes.
     */
    private final class CodesAttribues {

        private static final String PREFIXE = "ART-";
        /** Un caractere qu'aucun code saisi ne porte : le repere provisoire ne se confond avec rien. */
        private static final String PROVISOIRE = "\u0000";
        private final Map<String, String> parDesignation = new HashMap<>();
        /** Les designations que portent plusieurs articles du catalogue. */
        private final Set<String> ambigues = new java.util.HashSet<>();
        private final Set<String> pris = new java.util.HashSet<>();
        private int suivant = 1;

        CodesAttribues(Long entreprise) {
            for (Article article : articleRepository.findAllByIdEntreprise(entreprise)) {
                if (article.getCodeArticle() == null) {
                    continue;
                }
                pris.add(article.getCodeArticle());
                if (article.getDesignation() != null) {
                    String cle = cleDeDesignation(article.getDesignation());
                    if (parDesignation.putIfAbsent(cle, article.getCodeArticle()) != null) {
                        ambigues.add(cle);
                    }
                }
                if (article.getCodeArticle().matches(PREFIXE + "\\d{1,9}")) {
                    suivant = Math.max(suivant, Integer.parseInt(article.getCodeArticle().substring(PREFIXE.length())) + 1);
                }
            }
        }

        /** Vrai si plusieurs articles du catalogue repondent a cette designation. */
        boolean ambigu(String designation) {
            return ambigues.contains(cleDeDesignation(designation));
        }

        /**
         * Le code connu de cet article — au catalogue, ou deja attribue plus haut dans le fichier —,
         * sinon un repere provisoire tire de sa designation, qui sert a reconnaitre une seconde
         * ligne du meme article ; vide si la designation l'est.
         */
        String provisoire(String designation) {
            String cle = cleDeDesignation(designation);
            if (cle.isEmpty()) {
                return "";
            }
            String connu = parDesignation.get(cle);
            return connu != null ? connu : PROVISOIRE + cle;
        }

        boolean estProvisoire(String code) {
            return code.startsWith(PROVISOIRE);
        }

        /** Le code d'un article nouveau, attribue une fois sa ligne acceptee. */
        String attribuer(String designation) {
            String cle = cleDeDesignation(designation);
            return parDesignation.computeIfAbsent(cle, nouvelle -> {
                String code;
                do {
                    code = PREFIXE + String.format("%05d", suivant++);
                } while (!pris.add(code));
                return code;
            });
        }

        private static String cleDeDesignation(String designation) {
            return Normalizer.normalize(designation, Normalizer.Form.NFD)
                    .replaceAll("\\p{M}", "")
                    .toLowerCase(Locale.ROOT)
                    .replaceAll("\\s+", " ")
                    .trim();
        }
    }

    // --- la feuille des conditionnements ------------------------------------------------------

    /**
     * La feuille Conditionnements, cherchee partout sauf dans celle des articles : avec le modele,
     * les articles sont en premiere feuille ; avec une correspondance, ils peuvent etre n'importe ou,
     * et les conditionnements avant eux.
     */
    private Sheet feuilleConditionnements(Workbook classeur, Sheet articles) {
        for (int i = 0; i < classeur.getNumberOfSheets(); i++) {
            if (classeur.getSheetAt(i) != articles
                    && FEUILLE_CONDITIONNEMENTS.equals(EnTeteDeClasseur.cle(classeur.getSheetName(i)))) {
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

    private boolean vide(Row ligne, FormulaEvaluator calcul, Colonnes colonnes) {
        if (ligne == null) {
            return true;
        }
        for (Integer colonne : colonnes.principales()) {
            if (!texte(ligne.getCell(colonne), calcul).isEmpty()) {
                return false;
            }
        }
        return true;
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
