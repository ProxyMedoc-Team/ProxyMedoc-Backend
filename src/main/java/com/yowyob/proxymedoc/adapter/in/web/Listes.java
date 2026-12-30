package com.yowyob.proxymedoc.adapter.in.web;

import java.util.List;

/**
 * TEC-02 : champs de tri publiés par les listes ({@code ?tri=date}, {@code ?tri=-date}). Sans
 * paramètre, chaque liste garde son ordre habituel (documenté sur sa route).
 */
final class Listes {

    /** Toutes les listes datées : date de création de l'élément. */
    static final List<String> TRI_DATE = List.of("date");
    /** GET /api/officine/offres (défaut : par dénomination). */
    static final List<String> TRI_OFFRES = List.of("denomination", "disponible", "prix");

    private Listes() {
    }
}
