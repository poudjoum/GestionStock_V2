package com.jumpy.tech.gestionstock.gestiondestock.dto;

import java.math.BigDecimal;

/** Ce qui peut se vendre d'un article au comptoir du site actif, en unites de base. */
public record DisponibleDto(Long idArticle, BigDecimal quantite) {
}
