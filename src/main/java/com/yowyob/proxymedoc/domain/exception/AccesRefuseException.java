package com.yowyob.proxymedoc.domain.exception;

/** L'utilisateur est connu mais n'a pas le droit de faire cette action (traduit en HTTP 403). */
public class AccesRefuseException extends RuntimeException {
    public AccesRefuseException(String message) {
        super(message);
    }
}
