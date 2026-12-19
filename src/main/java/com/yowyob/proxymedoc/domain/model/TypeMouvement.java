package com.yowyob.proxymedoc.domain.model;

/** STK-02 : nature d'un mouvement de stock physique. */
public enum TypeMouvement {
    /** Réception de marchandise : quantité &gt; 0 ajoutée au physique. */
    ENTREE,
    /** Sortie hors réservation (casse, péremption, vente au comptoir) : quantité &gt; 0 retirée. */
    SORTIE,
    /** Correction signée (≠ 0) du physique. */
    AJUSTEMENT,
    /** Comptage : la quantité saisie devient le physique (≥ 0). */
    INVENTAIRE,
    /** Reprise du stock existant lors de la migration (jamais saisi). */
    REPRISE;

    /** Types qu'une officine peut saisir. */
    public boolean estSaisissable() {
        return this != REPRISE;
    }
}
