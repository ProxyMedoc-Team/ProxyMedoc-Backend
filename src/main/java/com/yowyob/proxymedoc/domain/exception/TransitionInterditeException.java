package com.yowyob.proxymedoc.domain.exception;

/** Changement de statut impossible depuis l'état actuel (traduit en HTTP 409). */
public class TransitionInterditeException extends RuntimeException {
    public TransitionInterditeException(String message) {
        super(message);
    }
}
