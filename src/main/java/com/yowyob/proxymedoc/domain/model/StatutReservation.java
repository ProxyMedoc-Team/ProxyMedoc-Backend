package com.yowyob.proxymedoc.domain.model;

public enum StatutReservation {
    EN_ATTENTE,
    VALIDE,
    EN_PREPARATION,
    PRETE,
    REFUSEE,
    ANNULEE,
    /** Retirée au comptoir : les unités bloquées sont sorties du stock. */
    RETIREE,
    /** Date d'expiration dépassée sans retrait. */
    EXPIREE
}
