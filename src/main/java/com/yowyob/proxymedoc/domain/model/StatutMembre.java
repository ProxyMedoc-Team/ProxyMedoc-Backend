package com.yowyob.proxymedoc.domain.model;

/**
 * Bloc 1 — IDN-06 : cycle de vie d'une appartenance à une officine.
 * <pre>
 * INVITE ──accepter──► ACTIF ──retirer──► RETIRE
 *   ├──refuser──► REFUSE
 *   └──annuler (titulaire)──► ANNULE
 * </pre>
 */
public enum StatutMembre {
    INVITE,
    ACTIF,
    REFUSE,
    ANNULE,
    RETIRE;

    public boolean estEnCours() {
        return this == INVITE || this == ACTIF;
    }
}
