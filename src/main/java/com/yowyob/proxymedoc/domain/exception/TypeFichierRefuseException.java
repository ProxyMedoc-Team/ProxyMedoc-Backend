package com.yowyob.proxymedoc.domain.exception;

/** Type ou contenu de fichier refusé (415). */
public class TypeFichierRefuseException extends RuntimeException {

    public TypeFichierRefuseException(String message) {
        super(message);
    }
}
