package com.yowyob.proxymedoc.domain.service;

/**
 * ADM-01 : aucun chiffre affiché s'il concerne moins de {@value #SEUIL} personnes. Zéro reste
 * affiché (il ne désigne personne) ; de 1 à {@value #SEUIL} - 1, le chiffre est masqué.
 */
public final class SeuilAnonymat {

    public static final int SEUIL = 5;

    private SeuilAnonymat() {
    }

    /** Le chiffre, ou {@code null} s'il est masqué. */
    public static Long masquer(long valeur) {
        return estMasque(valeur) ? null : valeur;
    }

    public static boolean estMasque(long valeur) {
        return valeur > 0 && valeur < SEUIL;
    }
}
