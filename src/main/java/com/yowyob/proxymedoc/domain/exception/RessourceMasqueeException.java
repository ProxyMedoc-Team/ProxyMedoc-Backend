package com.yowyob.proxymedoc.domain.exception;

/**
 * IDN-07 : l'objet existe mais appartient à un tiers. Répond 404 comme un objet absent (on ne révèle
 * pas son existence), mais le refus est journalisé comme un refus d'accès.
 */
public class RessourceMasqueeException extends IntrouvableException {

    private final String action;

    public RessourceMasqueeException(String message, String action) {
        super(message);
        this.action = action;
    }

    public String action() {
        return action;
    }
}
