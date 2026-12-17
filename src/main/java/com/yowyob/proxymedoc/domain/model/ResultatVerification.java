package com.yowyob.proxymedoc.domain.model;

/** Résultat de la vérification d'une ordonnance papier par le pharmacien (PAP-02). */
public enum ResultatVerification {
    CONFORME,
    /** Motif obligatoire. */
    NON_CONFORME,
    NON_VERIFIABLE
}
