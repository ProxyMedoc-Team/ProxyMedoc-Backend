package com.yowyob.proxymedoc.domain.model;

/** Rôle applicatif ProxyMédoc (l'identité elle-même est gérée par le Kernel AUTH). */
public enum Role {
    PATIENT,
    PHARMACIE,
    /** Prescripteur : n'émet une ordonnance que si son habilitation est valide (HabilitationPort). */
    MEDECIN,
    ADMIN
}
