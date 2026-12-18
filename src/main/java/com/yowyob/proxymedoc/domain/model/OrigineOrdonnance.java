package com.yowyob.proxymedoc.domain.model;

/** Provenance d'une prescription. */
public enum OrigineOrdonnance {
    /** Rédigée et émise par un médecin habilité, avec une signature technique (ORD-02). */
    ELECTRONIQUE,
    /**
     * Transcription par l'officine d'une ordonnance papier vérifiée (PAP-03). Ce n'est jamais une
     * prescription signée : elle sert seulement à réserver et à délivrer.
     */
    NUMERISEE
}
