package com.yowyob.proxymedoc.domain.model;

public enum StatutReservation {
    EN_ATTENTE,
    VALIDE,
    REFUSEE,
    ANNULEE,
    /** Date d'expiration dépassée sans retrait. */
    EXPIREE
}
