package com.jumpy.tech.gestionstock.gestiondestock.service.Impl;

import com.jumpy.tech.gestionstock.gestiondestock.config.security.Cloisonnement;
import com.jumpy.tech.gestionstock.gestiondestock.dto.RapportImportDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.RapportImportDto.LigneRefuseeDto;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Adresse;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Client;
import com.jumpy.tech.gestionstock.gestiondestock.entities.Fournisseur;
import com.jumpy.tech.gestionstock.gestiondestock.exception.ErrorCodes;
import com.jumpy.tech.gestionstock.gestiondestock.exception.InvalidEntityException;
import com.jumpy.tech.gestionstock.gestiondestock.importation.EnTeteDeClasseur;
import com.jumpy.tech.gestionstock.gestiondestock.importation.ModeleClasseur;
import com.jumpy.tech.gestionstock.gestiondestock.importation.ModeleClasseur.Colonne;
import com.jumpy.tech.gestionstock.gestiondestock.importation.ModeleClasseur.Controle;
import com.jumpy.tech.gestionstock.gestiondestock.importation.ModeleClasseur.Format;
import com.jumpy.tech.gestionstock.gestiondestock.repository.ClientRepository;
import com.jumpy.tech.gestionstock.gestiondestock.repository.FournisseurRepository;
import com.jumpy.tech.gestionstock.gestiondestock.service.ImportRepertoireService;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Voir {@link ImportRepertoireService}. */
@Service
@Slf4j
public class ImportRepertoireServiceImpl implements ImportRepertoireService {

    /**
     * Les colonnes du modele, dans l'ordre : les memes pour les clients et pour les fournisseurs.
     *
     * Le prenom vide fait une entreprise — « BTP Wouri SARL » —, rempli un particulier : c'est la
     * regle des fiches saisies a l'ecran, et le classeur n'a pas besoin d'une colonne de plus pour
     * le dire.
     */
    private static final List<String> COLONNES =
            List.of("nom", "prenom", "telephone", "courriel", "adresse", "ville", "pays");

    private static final int NOM = 0;
    private static final int PRENOM = 1;
    private static final int TELEPHONE = 2;
    private static final int COURRIEL = 3;
    private static final int ADRESSE = 4;
    private static final int VILLE = 5;
    private static final int PAYS = 6;

    private static final int LIGNES_MAX = 10_000;

    /** Assez pour refuser une faute de frappe, pas assez pour refuser une adresse inhabituelle. */
    private static final Pattern COURRIEL_VALIDE = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final ClientRepository clientRepository;
    private final FournisseurRepository fournisseurRepository;
    private final Cloisonnement cloisonnement;

    public ImportRepertoireServiceImpl(ClientRepository clientRepository,
                                       FournisseurRepository fournisseurRepository,
                                       Cloisonnement cloisonnement) {
        this.clientRepository = clientRepository;
        this.fournisseurRepository = fournisseurRepository;
        this.cloisonnement = cloisonnement;
    }

    @Override
    @Transactional
    public RapportImportDto importer(Repertoire repertoire, MultipartFile fichier, boolean simulation) {
        Long entreprise = cloisonnement.entrepriseCourante();
        if (entreprise == null) {
            throw new InvalidEntityException(
                    "Ce compte n'est rattaché à aucune entreprise : il n'y a pas de répertoire où importer",
                    ErrorCodes.IMPORT_NOT_VALID);
        }
        if (fichier == null || fichier.isEmpty()) {
            throw new InvalidEntityException("Aucun fichier n'a été reçu", ErrorCodes.IMPORT_NOT_VALID);
        }

        try (InputStream flux = fichier.getInputStream();
             Workbook classeur = WorkbookFactory.create(flux)) {

            Sheet feuille = classeur.getSheetAt(0);
            FormulaEvaluator calcul = classeur.getCreationHelper().createFormulaEvaluator();
            Row entete = verifierEntete(feuille, calcul);
            return parcourir(repertoire, feuille, entete.getRowNum() + 1, calcul, entreprise, simulation);

        } catch (IOException | RuntimeException echec) {
            if (echec instanceof InvalidEntityException connue) {
                throw connue;
            }
            log.warn("Classeur illisible a l'import du repertoire : {}", echec.getMessage());
            throw new InvalidEntityException(
                    "Ce fichier n'a pas pu être lu. Attendu : un classeur Excel (.xlsx) au format du modèle.",
                    ErrorCodes.IMPORT_NOT_VALID);
        }
    }

    /** L'en-tete, sous le bandeau du modele ou en premiere ligne d'un fichier brut. */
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

    private RapportImportDto parcourir(Repertoire repertoire, Sheet feuille, int premiere, FormulaEvaluator calcul,
                                       Long entreprise, boolean simulation) {
        // Les fiches deja en base, par telephone : une seule lecture, plutot qu'une requete par
        // ligne d'un fichier qui peut en compter des milliers.
        Map<String, Object> existantes = new HashMap<>();
        if (repertoire == Repertoire.CLIENTS) {
            for (Client c : clientRepository.findAllByIdEntreprise(entreprise)) {
                existantes.putIfAbsent(telephoneNormalise(c.getNumTel()), c);
            }
        } else {
            for (Fournisseur f : fournisseurRepository.findAllByIdEntreprise(entreprise)) {
                existantes.putIfAbsent(telephoneNormalise(f.getTel()), f);
            }
        }

        List<LigneRefuseeDto> refusees = new ArrayList<>();
        Map<String, Integer> dejaVus = new HashMap<>();
        int lues = 0;
        int creees = 0;
        int modifiees = 0;

        for (int index = premiere; index <= feuille.getLastRowNum(); index++) {
            Row ligne = feuille.getRow(index);
            if (vide(ligne, calcul)) {
                continue;
            }
            int numero = index + 1;
            lues++;
            if (lues > LIGNES_MAX) {
                throw new InvalidEntityException(
                        "Le fichier dépasse " + LIGNES_MAX + " lignes", ErrorCodes.IMPORT_NOT_VALID);
            }

            String nom = texte(ligne.getCell(NOM), calcul);
            String telephone = telephoneNormalise(texte(ligne.getCell(TELEPHONE), calcul));
            String courriel = texte(ligne.getCell(COURRIEL), calcul);

            String refus = null;
            if (nom.isEmpty()) {
                refus = "Nom absent";
            } else if (telephone.isEmpty()) {
                refus = "Téléphone absent : c'est lui qui reconnaît la fiche";
            } else if (telephone.length() < 8) {
                refus = "Téléphone trop court : au moins 8 chiffres";
            } else if (dejaVus.containsKey(telephone)) {
                refus = "Ce téléphone apparaît déjà ligne " + dejaVus.get(telephone) + " du fichier";
            } else if (courriel.isEmpty()) {
                // Exige a l'ecran comme ici : une fiche importee sans courriel ne pourrait plus etre
                // enregistree le jour ou on la corrige.
                refus = "Courriel absent";
            } else if (!COURRIEL_VALIDE.matcher(courriel).matches()) {
                refus = "Courriel illisible : « " + courriel + " »";
            }
            if (refus != null) {
                refusees.add(new LigneRefuseeDto(numero, nom.isEmpty() ? null : nom, refus));
                continue;
            }
            dejaVus.put(telephone, numero);

            Object existante = existantes.get(telephone);
            if (existante != null) {
                modifiees++;
            } else {
                creees++;
            }
            if (!simulation) {
                ecrire(repertoire, existante, ligne, calcul, entreprise);
            }
        }

        RapportImportDto rapport =
                new RapportImportDto(simulation, lues, creees, modifiees, List.copyOf(refusees));
        log.info("Import des {} de l'entreprise {} : {}", repertoire.pluriel, entreprise, rapport);
        return rapport;
    }

    private void ecrire(Repertoire repertoire, Object existante, Row ligne, FormulaEvaluator calcul,
                        Long entreprise) {
        String nom = texte(ligne.getCell(NOM), calcul);
        String prenom = texte(ligne.getCell(PRENOM), calcul);
        String telephone = texte(ligne.getCell(TELEPHONE), calcul);
        String courriel = texte(ligne.getCell(COURRIEL), calcul);
        Adresse adresse = adresse(ligne, calcul);

        if (repertoire == Repertoire.CLIENTS) {
            Client client = existante instanceof Client c ? c : new Client();
            client.setNom(nom);
            client.setPrenoms(prenom.isEmpty() ? null : prenom);
            client.setNumTel(telephone);
            client.setMail(courriel);
            if (adresse != null) {
                client.setAdresse(adresse);
            }
            client.setIdEntreprise(entreprise);
            clientRepository.save(client);
        } else {
            Fournisseur fournisseur = existante instanceof Fournisseur f ? f : new Fournisseur();
            fournisseur.setNom(nom);
            fournisseur.setPrenom(prenom.isEmpty() ? null : prenom);
            fournisseur.setTel(telephone);
            fournisseur.setMail(courriel);
            if (adresse != null) {
                fournisseur.setAdresse(adresse);
            }
            fournisseur.setIdEntreprise(entreprise);
            fournisseurRepository.save(fournisseur);
        }
    }

    /** L'adresse, si le fichier en porte une : une colonne vide ne doit pas effacer celle qu'on a. */
    private Adresse adresse(Row ligne, FormulaEvaluator calcul) {
        String rue = texte(ligne.getCell(ADRESSE), calcul);
        String ville = texte(ligne.getCell(VILLE), calcul);
        String pays = texte(ligne.getCell(PAYS), calcul);
        if (rue.isEmpty() && ville.isEmpty() && pays.isEmpty()) {
            return null;
        }
        Adresse adresse = new Adresse();
        adresse.setAdresse1(rue.isEmpty() ? null : rue);
        adresse.setVille(ville.isEmpty() ? null : ville);
        adresse.setPays(pays.isEmpty() ? null : pays);
        return adresse;
    }

    /**
     * Le telephone reduit a ses chiffres : « 6 90 12 34 56 », « 690-12-34-56 » et « 690123456 »
     * sont le meme numero. L'indicatif +237 est retire, pour qu'un fichier qui le porte reconnaisse
     * les fiches saisies sans lui.
     */
    static String telephoneNormalise(String brut) {
        if (brut == null) {
            return "";
        }
        String chiffres = brut.replaceAll("\\D", "");
        if (chiffres.startsWith("237") && chiffres.length() == 12) {
            chiffres = chiffres.substring(3);
        }
        return chiffres;
    }

    // --- lecture des cellules : les memes regles que l'import du catalogue --------------------

    private String texte(Cell cellule, FormulaEvaluator calcul) {
        if (cellule == null) {
            return "";
        }
        CellType type = cellule.getCellType() == CellType.FORMULA
                ? calcul.evaluateFormulaCell(cellule)
                : cellule.getCellType();
        return switch (type) {
            case STRING -> cellule.getStringCellValue().trim();
            // Un telephone saisi comme nombre : sans notation scientifique ni « .0 ».
            case NUMERIC -> {
                BigDecimal exact = BigDecimal.valueOf(cellule.getNumericCellValue()).stripTrailingZeros();
                yield exact.scale() <= 0 ? exact.toBigInteger().toString() : exact.toPlainString();
            }
            case BOOLEAN -> String.valueOf(cellule.getBooleanCellValue());
            default -> "";
        };
    }

    private boolean vide(Row ligne, FormulaEvaluator calcul) {
        if (ligne == null) {
            return true;
        }
        for (int colonne = 0; colonne < COLONNES.size(); colonne++) {
            if (!texte(ligne.getCell(colonne), calcul).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    // --- le modele ----------------------------------------------------------------------------

    @Override
    public byte[] modele(Repertoire repertoire) {
        boolean clients = repertoire == Repertoire.CLIENTS;
        String singulier = clients ? "client" : "fournisseur";
        String feuille = clients ? "Clients" : "Fournisseurs";

        try (ModeleClasseur modele = new ModeleClasseur("Modèle d'import des " + repertoire.pluriel)) {

            // Deux exemples : une personne, et une entreprise — dont le prenom reste vide.
            List<List<Object>> exemples = clients
                    ? List.of(
                        List.of("Ngo Bassa", "Aline", "677 11 22 33", "aline.ngobassa@exemple.cm", "Rue Joss", "Douala", "Cameroun"),
                        List.of("BTP Wouri SARL", "", "233 40 10 20", "achats@btpwouri.cm", "Zone industrielle Bassa", "Douala", "Cameroun"))
                    : List.of(
                        List.of("Cimencam", "", "233 50 50 50", "commandes@cimencam.cm", "Bonabéri", "Douala", "Cameroun"),
                        List.of("Tchoupo", "Martin", "699 88 77 66", "martin.tchoupo@exemple.cm", "Marché Mboppi", "Douala", "Cameroun"));

            // L'ordre est celui que le lecteur exige : COLONNES.
            modele.feuille(feuille, "Répertoire des " + repertoire.pluriel,
                    "Une ligne par " + singulier + ", à partir de la ligne 5. Les colonnes marquées * sont obligatoires ; "
                            + "survolez un en-tête pour son aide. Les lignes sur fond jaune sont des exemples : "
                            + "remplacez-les ou supprimez-les, sinon elles seront importées. "
                            + "Ne modifiez ni l'ordre ni les en-têtes des colonnes.",
                    List.of(
                            new Colonne("Nom", true, Format.TEXTE, 26, "Texte",
                                    clients ? "Ngo Bassa" : "Cimencam",
                                    "Le nom de famille d'une personne, ou la raison sociale d'une entreprise.",
                                    new Controle.Libre(255)),
                            new Colonne("Prénom", false, Format.TEXTE, 18, "Texte",
                                    clients ? "Aline" : "Martin",
                                    "Laissez vide pour une entreprise : la colonne Nom porte alors sa raison sociale.",
                                    new Controle.Libre(255)),
                            new Colonne("Téléphone", true, Format.TEXTE, 18, "Au moins 8 chiffres",
                                    "677 11 22 33",
                                    "Identifie la fiche : réimporter le même numéro la met à jour. Espaces, tirets et "
                                            + "indicatif +237 sont acceptés.",
                                    new Controle.Libre(30)),
                            new Colonne("Courriel", true, Format.TEXTE, 30, "Adresse de courriel",
                                    clients ? "aline.ngobassa@exemple.cm" : "commandes@cimencam.cm",
                                    "Une adresse de la forme nom@domaine.cm.",
                                    new Controle.Courriel()),
                            new Colonne("Adresse", false, Format.TEXTE, 28, "Texte",
                                    clients ? "Rue Joss" : "Bonabéri",
                                    "Rue, quartier ou repère. Une adresse vide ne remplace pas celle déjà enregistrée.",
                                    new Controle.Libre(255)),
                            new Colonne("Ville", false, Format.TEXTE, 16, "Texte", "Douala",
                                    "La ville.", new Controle.Libre(100)),
                            new Colonne("Pays", false, Format.TEXTE, 16, "Texte", "Cameroun",
                                    "Le pays.", new Controle.Libre(100))),
                    exemples);

            modele.modeDEmploi("Importer vos " + repertoire.pluriel + " — mode d'emploi",
                    List.of(
                            "Remplissez la feuille « " + feuille + " » : une ligne par " + singulier
                                    + ", à partir de la ligne 5, sous les en-têtes verts.",
                            "Supprimez ou remplacez les lignes d'exemple sur fond jaune.",
                            "Enregistrez le fichier au format Excel (.xlsx), puis déposez-le dans l'écran d'import.",
                            "Vérifiez le compte rendu affiché : rien n'est enregistré tant que vous n'avez pas cliqué sur « Importer »."),
                    List.of(
                            "Un " + singulier + " déjà présent est reconnu par son téléphone : le réimporter met sa fiche "
                                    + "à jour au lieu d'en créer une seconde.",
                            "Deux lignes portant le même téléphone sont refusées : une seule fiche par numéro.",
                            "Une ligne en erreur est signalée avec son numéro et la raison ; les autres sont importées normalement.",
                            "Le fichier peut compter jusqu'à " + LIGNES_MAX + " lignes."));

            return modele.octets();
        } catch (IOException echec) {
            throw new InvalidEntityException("Le modèle n'a pas pu être produit", ErrorCodes.IMPORT_NOT_VALID);
        }
    }
}
