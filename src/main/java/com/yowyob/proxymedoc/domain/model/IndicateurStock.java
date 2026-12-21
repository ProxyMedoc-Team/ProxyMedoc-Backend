package com.yowyob.proxymedoc.domain.model;

/** STK-04 : ce que le public voit du stock d'une offre (jamais la quantité exacte). */
public enum IndicateurStock {
    DISPONIBLE,
    /** Disponible ≤ seuil d'alerte (ou ≤ 2 sans seuil). */
    STOCK_FAIBLE,
    RUPTURE,
    /** L'officine ne délivre pas ce produit pour le moment. */
    NON_DELIVRABLE
}
