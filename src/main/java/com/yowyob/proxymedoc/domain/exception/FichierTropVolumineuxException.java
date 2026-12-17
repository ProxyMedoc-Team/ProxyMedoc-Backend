package com.yowyob.proxymedoc.domain.exception;

/** Fichier trop volumineux (413). */
public class FichierTropVolumineuxException extends RuntimeException {

    public FichierTropVolumineuxException(String message) {
        super(message);
    }
}
