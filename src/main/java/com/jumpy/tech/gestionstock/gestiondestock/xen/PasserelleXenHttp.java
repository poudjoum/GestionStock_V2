package com.jumpy.tech.gestionstock.gestiondestock.xen;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Xen par son API, comme le compte technique {@code app-stock} de son Keycloak.
 *
 * Le jeton est garde jusqu'a trente secondes de son expiration, et redemande sur un 401. Un 4xx est
 * un refus de Xen, avec son motif ; tout le reste est a reessayer.
 */
@Component
@Slf4j
class PasserelleXenHttp implements PasserelleXen {

    private static final ParameterizedTypeReference<Map<String, Object>> OBJET = new ParameterizedTypeReference<>() {
    };
    private static final String API = "/api/v1/merchant-payments";

    private final String adresse;
    private final String adresseDuJeton;
    private final String client;
    private final String secret;
    private final RestClient http;
    private String jeton;
    private Instant jetonExpire = Instant.EPOCH;

    @Autowired
    PasserelleXenHttp(@Value("${app.xen.adresse:}") String adresse,
                      @Value("${app.xen.adresseDuJeton:}") String adresseDuJeton,
                      @Value("${app.xen.client:app-stock}") String client,
                      @Value("${app.xen.secret:}") String secret) {
        this(adresse, adresseDuJeton, client, secret, RestClient.builder().requestFactory(requetes()));
    }

    PasserelleXenHttp(String adresse, String adresseDuJeton, String client, String secret, RestClient.Builder http) {
        this.adresse = adresse == null ? "" : adresse.replaceAll("/+$", "");
        this.adresseDuJeton = StringUtils.hasText(adresseDuJeton) ? adresseDuJeton
                : this.adresse + "/auth/realms/xen/protocol/openid-connect/token";
        this.client = client;
        this.secret = secret;
        this.http = http.build();
        log.info(active() ? "Paiement Xen actif ({})" : "Paiement Xen inactif{}", active() ? this.adresse : "");
    }

    private static SimpleClientHttpRequestFactory requetes() {
        SimpleClientHttpRequestFactory requetes = new SimpleClientHttpRequestFactory();
        // Un caissier attend derriere : mieux vaut lui dire que Xen ne repond pas.
        requetes.setConnectTimeout(Duration.ofSeconds(5));
        requetes.setReadTimeout(Duration.ofSeconds(15));
        return requetes;
    }

    @Override
    public boolean active() {
        return StringUtils.hasText(adresse) && StringUtils.hasText(secret);
    }

    @Override
    public String adresseAPayer(String reference) {
        return adresse + "/payer/" + reference;
    }

    @Override
    public Etat demander(Demande demande) {
        Map<String, Object> corps = new LinkedHashMap<>();
        corps.put("merchantId", demande.commerce());
        corps.put("orderReference", demande.commande());
        corps.put("description", demande.description());
        if (demande.numeroClient() != null) {
            corps.put("customerPhone", demande.numeroClient());
        }
        corps.put("amount", demande.montant());
        corps.put("currency", "XAF");
        return etat(appeler(HttpMethod.POST, API, corps, demande.cle()));
    }

    @Override
    public Etat lire(String reference) {
        return etat(appeler(HttpMethod.GET, API + "/" + reference, null, null));
    }

    @Override
    public Etat encaisser(String reference, BigDecimal montant) {
        return etat(appeler(HttpMethod.POST, API + "/" + reference + "/capture",
                Map.of("merchantAmount", montant, "payees", List.of()), null));
    }

    @Override
    public Etat annuler(String reference) {
        return etat(appeler(HttpMethod.POST, API + "/" + reference + "/cancel", Map.of("duePayees", List.of()), null));
    }

    @Override
    public String rembourser(String cle, String commerce, String numeroClient, BigDecimal montant, String description) {
        Map<String, Object> reponse = appeler(HttpMethod.POST, API + "/payouts", Map.of(
                "merchantId", commerce, "currency", "XAF", "description", description,
                "payees", List.of(Map.of("kind", "PHONE", "id", numeroClient, "amount", montant))), cle);
        return texte(reponse, "reference");
    }

    @Override
    public Compte declarer(String commerce, String nom, String numeroGerant) {
        return compte(appeler(HttpMethod.PUT, API + "/merchants/" + commerce,
                Map.of("name", nom, "ownerPhone", numeroGerant), null), List.of());
    }

    @Override
    @SuppressWarnings("unchecked")
    public Compte releve(String commerce, int limite) {
        Map<String, Object> reponse = appeler(HttpMethod.GET,
                API + "/merchants/" + commerce + "/statement?limit=" + limite, null, null);
        List<Map<String, Object>> lignes = (List<Map<String, Object>>) reponse.getOrDefault("movements", List.of());
        return compte((Map<String, Object>) reponse.get("merchant"), lignes.stream()
                .map(m -> new Mouvement(texte(m, "operationType"), texte(m, "reference"), date(m.get("at")),
                        nombre(m.get("amount"))))
                .toList());
    }

    // --- l'echange ----------------------------------------------------------------------------

    private Map<String, Object> appeler(HttpMethod methode, String chemin, Object corps, String cle) {
        if (!active()) {
            throw new XenException("Le paiement Xen n'est pas configuré sur cette installation", true);
        }
        try {
            Map<String, Object> reponse;
            try {
                reponse = envoyer(methode, chemin, corps, cle, jeton(false));
            } catch (RestClientResponseException refuse) {
                if (refuse.getStatusCode().value() != 401) {
                    throw refuse;
                }
                // Le jeton a ete revoque plus tot que prevu : un nouveau, et un seul essai de plus.
                reponse = envoyer(methode, chemin, corps, cle, jeton(true));
            }
            if (reponse == null) {
                throw new XenException("Xen a répondu sans rien dire", false);
            }
            return reponse;
        } catch (RestClientResponseException e) {
            int code = e.getStatusCode().value();
            boolean refus = e.getStatusCode().is4xxClientError() && code != 401 && code != 403 && code != 408 && code != 429;
            log.warn("Xen {} {} : {} {}", methode, chemin, code, refus ? detail(e) : "");
            throw new XenException(refus ? detail(e) : "Xen ne répond pas correctement (" + code + ")", refus);
        } catch (RestClientException e) {
            log.warn("Xen {} {} : {}", methode, chemin, e.getMessage());
            throw new XenException("Xen est injoignable pour le moment", false);
        }
    }

    private Map<String, Object> envoyer(HttpMethod methode, String chemin, Object corps, String cle, String jeton) {
        RestClient.RequestBodySpec requete = http.method(methode).uri(URI.create(adresse + chemin))
                .header("Authorization", "Bearer " + jeton);
        if (cle != null) {
            requete.header("Idempotency-Key", cle);
        }
        if (corps != null) {
            requete.contentType(MediaType.APPLICATION_JSON).body(corps);
        }
        return requete.retrieve().body(OBJET);
    }

    private synchronized String jeton(boolean nouveau) {
        if (!nouveau && jeton != null && Instant.now().isBefore(jetonExpire)) {
            return jeton;
        }
        MultiValueMap<String, String> formulaire = new LinkedMultiValueMap<>();
        formulaire.add("grant_type", "client_credentials");
        formulaire.add("client_id", client);
        formulaire.add("client_secret", secret);
        Map<String, Object> reponse;
        try {
            reponse = http.post().uri(URI.create(adresseDuJeton))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(formulaire).retrieve().body(OBJET);
        } catch (RestClientResponseException e) {
            // Un secret faux : ce n'est pas la demande du caissier qui est refusee.
            log.error("Xen refuse le compte technique {} ({})", client, e.getStatusCode().value());
            throw new XenException("Xen refuse la connexion de GestionStock", false);
        }
        String valeur = reponse == null ? null : texte(reponse, "access_token");
        if (valeur == null) {
            throw new XenException("Xen n'a pas donné de jeton", false);
        }
        long secondes = reponse.get("expires_in") instanceof Number n ? n.longValue() : 60;
        jeton = valeur;
        jetonExpire = Instant.now().plusSeconds(Math.max(0, secondes - 30));
        return jeton;
    }

    private static String detail(RestClientResponseException e) {
        try {
            Map<String, Object> corps = e.getResponseBodyAs(OBJET);
            String detail = corps == null ? null : texte(corps, "detail");
            if (StringUtils.hasText(detail)) {
                return detail;
            }
        } catch (RuntimeException illisible) {
            // corps vide ou qui n'est pas du JSON : le code suffit
        }
        return "Xen a refusé la demande (" + e.getStatusCode().value() + ")";
    }

    private static Etat etat(Map<String, Object> m) {
        String reference = texte(m, "reference");
        String statut = texte(m, "status");
        if (reference == null || statut == null) {
            throw new XenException("Réponse de Xen incomplète", false);
        }
        return new Etat(reference, statut, texte(m, "customerPhone"), date(m.get("authorizationExpiresAt")),
                nombre(m.get("heldAmount")));
    }

    private static Compte compte(Map<String, Object> m, List<Mouvement> mouvements) {
        if (m == null) {
            throw new XenException("Réponse de Xen incomplète", false);
        }
        return new Compte(texte(m, "name"), texte(m, "ownerPhone"), nombre(m.get("balance")), mouvements);
    }

    private static String texte(Map<String, Object> m, String champ) {
        Object valeur = m.get(champ);
        return valeur == null ? null : valeur.toString();
    }

    private static BigDecimal nombre(Object valeur) {
        return valeur == null ? BigDecimal.ZERO : new BigDecimal(valeur.toString());
    }

    private static Instant date(Object valeur) {
        return valeur == null ? null : Instant.parse(valeur.toString());
    }
}
