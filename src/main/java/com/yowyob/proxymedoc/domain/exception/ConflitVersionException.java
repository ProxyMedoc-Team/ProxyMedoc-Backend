package com.yowyob.proxymedoc.domain.exception;

/** L'objet a été modifié entre-temps : relire puis réessayer (409, code CONFLIT_VERSION). */
public class ConflitVersionException extends RuntimeException {

    public ConflitVersionException(String message) {
        super(message);
    }
}
