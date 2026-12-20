package com.yowyob.proxymedoc.domain.model;

/**
 * IDN-05. EXPIREE : la date d'expiration est passée ; une habilitation VALIDEE ou SUSPENDUE le
 * devient d'elle-même le lendemain de cette date (voir {@link Habilitation#statutEffectif}).
 */
public enum StatutHabilitation {
    DEMANDEE,
    VALIDEE,
    REJETEE,
    SUSPENDUE,
    EXPIREE
}
