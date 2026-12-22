package com.jumpy.tech.gestionstock.gestiondestock.dto;

import java.time.Instant;

/** Une livraison d'une commande client, et sa facture. Nulle : livree avant qu'on ne facture d'office. */
public record VenteDeCommandeDto(Long idVente, Instant date, FactureDto facture) {
}
