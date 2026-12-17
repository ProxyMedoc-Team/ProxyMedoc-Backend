package com.yowyob.proxymedoc.domain.model;

/**
 * Ce que le public voit du stock d'une offre (STK-04) : jamais la quantité exacte. Le stock
 * affiché est indicatif.
 */
public enum IndicateurStock {
    DISPONIBLE,
    /** Disponible, mais au plus égal au seuil d'alerte fixé par l'officine. */
    STOCK_FAIBLE,
    RUPTURE
}
