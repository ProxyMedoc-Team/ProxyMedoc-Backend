package com.yowyob.proxymedoc.domain.model;

/** Partage d'une prescription avec une officine (PAR-01 à PAR-03). */
public enum StatutPartage {
    ACTIF,
    /** Révoqué par le patient (ou remplacé par un transfert). */
    REVOQUE,
    /** Fin automatique : expiration, annulation ou délivrance totale de la prescription. */
    TERMINE
}
