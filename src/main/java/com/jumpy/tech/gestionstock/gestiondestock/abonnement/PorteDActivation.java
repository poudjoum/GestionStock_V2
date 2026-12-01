package com.jumpy.tech.gestionstock.gestiondestock.abonnement;

import com.jumpy.tech.gestionstock.gestiondestock.config.security.service.UserDetailsImpl;
import com.jumpy.tech.gestionstock.gestiondestock.exception.AccesRefuseException;
import com.jumpy.tech.gestionstock.gestiondestock.exception.ErrorCodes;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;
import java.util.Set;

import static com.jumpy.tech.gestionstock.gestiondestock.utils.Constants.APP_ROOT;

/**
 * Ce qu'un commerce pas encore active ne peut pas faire : vendre, acheter, faire bouger le stock.
 *
 * Il peut tout le reste, et c'est le but : son gerant s'inscrit, remplit l'assistant, importe son
 * catalogue et ses clients, regle ses tickets — et le jour ou l'editeur l'active, il vend. Fermer
 * la porte entiere l'obligerait a attendre pour preparer, et l'activation trouverait un magasin
 * vide.
 *
 * Les routes se ferment par leur prefixe et pour les seules ecritures : lire une liste vide de
 * ventes ne fait de tort a personne, et l'ecran qui la montre n'a pas a tomber en erreur.
 */
@Configuration
public class PorteDActivation implements HandlerInterceptor, WebMvcConfigurer {

    /** Les gestes du commerce en activite. Tout ce qui ne commence pas ainsi reste ouvert. */
    static final List<String> PREFIXES_FERMES = List.of(
            "/ventes", "/commandes-clients", "/commandes-fournisseurs", "/mouvements", "/transferts",
            "/inventaires", "/factures", "/reappro", "/bons");

    private static final Set<String> LECTURES = Set.of("GET", "HEAD", "OPTIONS");

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/" + APP_ROOT + "/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest requete, HttpServletResponse reponse, Object handler) {
        if (LECTURES.contains(requete.getMethod()) || !fermee(requete.getRequestURI(), requete.getContextPath())) {
            return true;
        }
        Authentication authentification = SecurityContextHolder.getContext().getAuthentication();
        if (authentification != null && authentification.getPrincipal() instanceof UserDetailsImpl compte
                && compte.getIdEntreprise() != null && !compte.isCommerceActive()) {
            throw new AccesRefuseException(
                    "Votre commerce attend son activation : vous pouvez le configurer, pas encore vendre ni "
                            + "faire bouger le stock.",
                    ErrorCodes.COMMERCE_EN_ATTENTE,
                    List.of("L'activation est faite par l'éditeur, généralement dans la journée."));
        }
        return true;
    }

    static boolean fermee(String uri, String contexte) {
        String chemin = uri.substring(contexte == null ? 0 : contexte.length());
        String racine = "/" + APP_ROOT;
        if (!chemin.startsWith(racine)) {
            return false;
        }
        String reste = chemin.substring(racine.length());
        return PREFIXES_FERMES.stream().anyMatch(p -> reste.equals(p) || reste.startsWith(p + "/"));
    }
}
