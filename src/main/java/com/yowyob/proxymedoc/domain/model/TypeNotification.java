package com.yowyob.proxymedoc.domain.model;

public enum TypeNotification {
    RESERVATION,
    RUPTURE_STOCK,
    DISPONIBILITE,
    ADMIN,
    ORDONNANCE,
    /** Changement de statut du compte pharmacie (validation, suspension...). */
    COMPTE,
    /** Nouveau message patient–officine sur une réservation (MSG-01). */
    MESSAGE
}
