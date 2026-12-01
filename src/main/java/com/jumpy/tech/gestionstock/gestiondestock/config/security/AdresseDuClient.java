package com.jumpy.tech.gestionstock.gestiondestock.config.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.util.StringUtils;

/**
 * L'adresse de qui appelle, pour compter ses tentatives.
 *
 * Derriere le tunnel Cloudflare, la vraie adresse est dans CF-Connecting-IP ; celle de la requete
 * serait celle du tunnel, la meme pour tout le monde. Ces en-tetes ne valent que si l'API n'est
 * joignable que par le tunnel et le relais nginx : un appel direct sur le port de l'API pourrait
 * les forger. D'ou la liaison des ports a 127.0.0.1 sur le serveur.
 */
public final class AdresseDuClient {

    private AdresseDuClient() {
    }

    public static String de(HttpServletRequest requete) {
        if (requete == null) {
            return null;
        }
        String cloudflare = requete.getHeader("CF-Connecting-IP");
        if (StringUtils.hasText(cloudflare)) {
            return cloudflare.trim();
        }
        String relais = requete.getHeader("X-Forwarded-For");
        if (StringUtils.hasText(relais)) {
            return relais.split(",")[0].trim();
        }
        return requete.getRemoteAddr();
    }
}
