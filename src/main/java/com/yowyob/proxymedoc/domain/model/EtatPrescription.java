package com.yowyob.proxymedoc.domain.model;

/** État affiché d'une prescription : statut enregistré, complété par le suivi des lignes (ORD-07). */
public enum EtatPrescription {
    BROUILLON,
    EMISE,
    PARTIELLEMENT_DELIVREE,
    TOTALEMENT_DELIVREE,
    ANNULEE,
    EXPIREE,
    REMPLACEE
}
