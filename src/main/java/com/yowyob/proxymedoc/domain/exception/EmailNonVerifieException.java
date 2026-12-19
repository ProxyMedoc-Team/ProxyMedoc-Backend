package com.yowyob.proxymedoc.domain.exception;

/**
 * Le compte existe et le mot de passe est bon, mais le Kernel exige que l'adresse email soit
 * vérifiée avant toute connexion (traduit en HTTP 403, code EMAIL_NON_VERIFIE).
 */
public class EmailNonVerifieException extends RuntimeException {
    public EmailNonVerifieException(String message) {
        super(message);
    }
}
