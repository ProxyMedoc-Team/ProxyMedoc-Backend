package com.yowyob.proxymedoc.domain.model;

/**
 * Statut enregistré d'une prescription. Les états « partiellement / totalement délivrée » ne sont
 * jamais saisis : ils sont calculés à partir des lignes ({@link EtatPrescription}).
 */
public enum StatutPrescription {
    BROUILLON,
    EMISE,
    /** Reliquat annulé par le prescripteur ; les délivrances déjà faites restent. */
    ANNULEE,
    /** Date d'expiration dépassée (tâche planifiée). */
    EXPIREE,
    /** Corrigée par le prescripteur (ORD-05) : une nouvelle version liée la remplace. */
    REMPLACEE
}
