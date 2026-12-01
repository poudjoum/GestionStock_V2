package com.jumpy.tech.gestionstock.gestiondestock.exception;

import lombok.Getter;

import java.util.List;

/**
 * Un geste refuse pour une raison que l'utilisateur doit lire : un 403 qui parle.
 *
 * Le 403 nu de Spring Security dit « interdit » sans dire pourquoi. Celui-ci dit au gerant que son
 * commerce attend l'activation, ou que son abonnement a expire, et ce qu'il peut y faire.
 */
@Getter
public class AccesRefuseException extends RuntimeException {

    private final ErrorCodes errorCode;
    private final List<String> errors;
    /** 403 d'ordinaire ; 429 quand c'est la cadence, et non la personne, qui est refusee. */
    private final int statut;

    public AccesRefuseException(String message, ErrorCodes errorCode) {
        this(message, errorCode, List.of());
    }

    public AccesRefuseException(String message, ErrorCodes errorCode, List<String> errors) {
        this(message, errorCode, errors, 403);
    }

    public AccesRefuseException(String message, ErrorCodes errorCode, List<String> errors, int statut) {
        super(message);
        this.errorCode = errorCode;
        this.errors = errors;
        this.statut = statut;
    }
}
