package com.yowyob.proxymedoc.domain.exception;

/** Trop de demandes rapprochées (traduit en HTTP 429, avec l'attente avant de réessayer). */
public class TropDeDemandesException extends RuntimeException {

    private final long reessayerDansSecondes;

    public TropDeDemandesException(String message, long reessayerDansSecondes) {
        super(message);
        this.reessayerDansSecondes = Math.max(1, reessayerDansSecondes);
    }

    public long reessayerDansSecondes() {
        return reessayerDansSecondes;
    }
}
