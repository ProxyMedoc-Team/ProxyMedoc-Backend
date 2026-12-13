package com.yowyob.proxymedoc.domain.exception;

/** Email ou mot de passe refusé (traduit en HTTP 401). */
public class IdentifiantsInvalidesException extends RuntimeException {
    public IdentifiantsInvalidesException(String message) {
        super(message);
    }
}
