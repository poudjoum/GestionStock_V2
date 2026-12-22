package com.jumpy.tech.gestionstock.gestiondestock.controller.api;

import com.jumpy.tech.gestionstock.gestiondestock.dto.LigneReceptionDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.LigneVenteDto;
import com.jumpy.tech.gestionstock.gestiondestock.dto.VenteDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

import static com.jumpy.tech.gestionstock.gestiondestock.utils.Constants.APP_ROOT;

public interface VenteControllerApi {

    @PostMapping(path = APP_ROOT+"/ventes/create")
    ResponseEntity<VenteDto> save(@RequestBody VenteDto dto);

    /**
     * Envoie une vente faite sans reseau : `referenceClient` et `datevente` sont obligatoires.
     *
     * ```
     * { "code": "V-1042", "referenceClient": "3f2a9c1e-...", "datevente": "2026-09-21T09:14:00Z",
     *   "ligneVente": [ { "article": { "id": 5 }, "quantite": 2, "prixUnitaire": 5000 } ] }
     * ```
     *
     * Rejouer la meme reference rend la vente deja enregistree, sans en creer une seconde ni
     * sortir le stock deux fois : c'est ce qui permet a un poste qui a perdu le reseau de
     * reessayer sans savoir si son premier envoi est passe.
     *
     * Le stock ne s'oppose pas a cette vente — elle a eu lieu. S'il passe sous zero, l'article
     * remonte dans `/stock/alertes` avec le statut `NEGATIF` : il reclame un comptage, pas une
     * commande.
     */
    @PostMapping(path = APP_ROOT+"/ventes/synchronisation", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<VenteDto> synchroniser(@RequestBody VenteDto dto);

    @GetMapping(path = APP_ROOT+"/ventes/{id}")
    ResponseEntity<VenteDto> findById(@PathVariable Long id);

    @GetMapping(path = APP_ROOT+"/ventes/all")
    ResponseEntity<List<VenteDto>> findAll();

    /** Liste paginee : `?page=0&size=20&sort=code,asc`. */
    @GetMapping(path = APP_ROOT+"/ventes")
    ResponseEntity<Page<VenteDto>> findAll(Pageable pageable);

    // Deux corrections ici. Le chemin partageait le motif de findById — `/ventes/{id}` et
    // `/ventes/{codeVente}` sont indiscernables — et le parametre n'etait pas annote : sans
    // @PathVariable, Spring n'y injectait rien et la recherche partait avec un code vide.
    @GetMapping(path = APP_ROOT+"/ventes/code/{codeVente}")
    ResponseEntity<VenteDto> findVenteByCode(@PathVariable("codeVente") String codeVente);

    // --- Correction d'une vente -------------------------------------------------------------
    // Contrairement a une commande, une vente a deja sorti sa marchandise : chacune de ces
    // operations ecrit un mouvement de compensation, et ne se contente pas de reecrire la ligne.

    @GetMapping(path = APP_ROOT+"/ventes/{idVente}/lignes")
    ResponseEntity<List<LigneVenteDto>> lignes(@PathVariable Long idVente);

    /**
     * Ajoute un article a une vente en cours : le geste du comptoir, ou le panier se construit
     * article par article. La sortie de stock est immediate.
     */
    @PostMapping(path = APP_ROOT+"/ventes/{idVente}/lignes", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<LigneVenteDto> ajouterLigne(@PathVariable Long idVente,
                                               @RequestBody LigneVenteDto ligne);

    /** Attribue ou change le client d'une vente, tant qu'elle n'est ni annulee ni facturee. */
    @PatchMapping(path = APP_ROOT+"/ventes/{idVente}/client/{idClient}")
    ResponseEntity<VenteDto> attribuerClient(@PathVariable Long idVente, @PathVariable Long idClient);

    /**
     * Cree la vente qui sert une commande client validee, et passe la commande en livree. Le
     * client de la commande devient celui de la vente.
     */
    @PostMapping(path = APP_ROOT+"/commandes-clients/{idCommandeClient}/vente")
    ResponseEntity<VenteDto> servirCommandeClient(@PathVariable Long idCommandeClient);

    /**
     * Sert une partie de la commande : `[{ "idLigne": 12, "quantite": 3 }]`.
     *
     * Un corps vide vaut « tout ce qui reste du ». La commande passe partiellement livree tant
     * qu'il reste quelque chose, et se sert a nouveau quand la marchandise arrive.
     */
    @PostMapping(path = APP_ROOT+"/commandes-clients/{idCommandeClient}/vente-partielle",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<VenteDto> servirPartiellement(@PathVariable Long idCommandeClient,
                                                 @RequestBody List<LigneReceptionDto> partiel);

    /** Les livraisons d'une commande et leurs factures : ce que le client doit encore dessus. */
    @GetMapping(path = APP_ROOT+"/commandes-clients/{idCommandeClient}/factures")
    ResponseEntity<List<com.jumpy.tech.gestionstock.gestiondestock.dto.VenteDeCommandeDto>> facturesDeCommande(@PathVariable Long idCommandeClient);

    /** Facture les livraisons qui ne le sont pas : celles d'avant la facturation d'office. */
    @PostMapping(path = APP_ROOT+"/commandes-clients/{idCommandeClient}/factures")
    ResponseEntity<List<com.jumpy.tech.gestionstock.gestiondestock.dto.VenteDeCommandeDto>> facturerCommande(@PathVariable Long idCommandeClient);

    /** Annule la vente et remet sa marchandise en magasin. La vente reste lisible. */
    @PostMapping(path = APP_ROOT+"/ventes/{idVente}/annulation")
    ResponseEntity<VenteDto> annuler(@PathVariable Long idVente);

    @PatchMapping(path = APP_ROOT+"/ventes/{idVente}/lignes/{idLigne}")
    ResponseEntity<LigneVenteDto> modifierQuantite(@PathVariable Long idVente,
                                                   @PathVariable Long idLigne,
                                                   @RequestParam BigDecimal quantite);

    @DeleteMapping(path = APP_ROOT+"/ventes/{idVente}/lignes/{idLigne}")
    ResponseEntity<Void> retirerLigne(@PathVariable Long idVente, @PathVariable Long idLigne);

    // La barre oblique manquait : le chemin valait « gestiondestock/v1ventes/delete/{id} », que
    // personne ne pouvait appeler.
    @DeleteMapping(path = APP_ROOT+"/ventes/delete/{id}")
    ResponseEntity delete(@PathVariable Long id);
}
