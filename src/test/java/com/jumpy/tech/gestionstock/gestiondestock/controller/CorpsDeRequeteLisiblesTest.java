package com.jumpy.tech.gestionstock.gestiondestock.controller;

import com.jumpy.tech.gestionstock.gestiondestock.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.exc.InvalidDefinitionException;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Chaque corps de requete de l'API se lit — et chaque objet qu'il contient.
 *
 * Le passage a Jackson 3 (Spring Boot 4) a cesse de construire les DTO Lombok qui n'avaient qu'un
 * `@Builder` : faute de constructeur vide, une vente ou un mouvement de stock envoye par le front
 * etait refuse. Les tests passent presque tous par les services, pas par HTTP : deux seulement
 * l'ont vu, sur vingt-trois classes touchees. Ce test fait le tour de toutes les routes plutot
 * que d'attendre qu'un ecran tombe.
 */
class CorpsDeRequeteLisiblesTest extends AbstractIntegrationTest {

    private static final String PAQUET = "com.jumpy.tech.gestionstock.gestiondestock";

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping routes;

    @Autowired
    private ObjectMapper json;

    @Test
    void chaque_corps_de_requete_se_construit_depuis_le_json() {
        Set<Class<?>> aLire = new LinkedHashSet<>();
        for (HandlerMethod methode : routes.getHandlerMethods().values()) {
            for (MethodParameter parametre : methode.getMethodParameters()) {
                if (parametre.hasParameterAnnotation(RequestBody.class)) {
                    collecter(parametre.getGenericParameterType(), aLire);
                }
            }
        }

        List<String> illisibles = new ArrayList<>();
        for (Class<?> type : aLire) {
            try {
                json.readValue("{}", type);
            } catch (InvalidDefinitionException e) {
                illisibles.add(type.getSimpleName() + " : " + e.getOriginalMessage());
            }
        }

        assertThat(aLire).as("les corps de requete de l'API").isNotEmpty();
        assertThat(illisibles).isEmpty();
    }

    /** Le type et, recursivement, ceux de ses champs : seulement nos classes, jamais les enums. */
    private void collecter(Type type, Set<Class<?>> vus) {
        if (type instanceof ParameterizedType generique) {
            for (Type argument : generique.getActualTypeArguments()) {
                collecter(argument, vus);
            }
            return;
        }
        if (!(type instanceof Class<?> classe) || classe.isEnum() || classe.isInterface()
                || classe.getPackageName().indexOf(PAQUET) != 0 || !vus.add(classe)) {
            return;
        }
        for (Class<?> c = classe; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field champ : c.getDeclaredFields()) {
                if (!Modifier.isStatic(champ.getModifiers())) {
                    collecter(champ.getGenericType(), vus);
                }
            }
        }
    }
}
