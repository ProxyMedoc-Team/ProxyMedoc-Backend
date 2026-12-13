package com.yowyob.proxymedoc.domain.exception;

/**
 * Ressource absente, ou non visible par l'utilisateur : on ne révèle pas son existence
 * (traduit en HTTP 404).
 */
public class IntrouvableException extends RuntimeException {
    public IntrouvableException(String message) {
        super(message);
    }
}
