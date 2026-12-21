package com.yowyob.proxymedoc.domain.model;

/** PHA-04 : état d'une officine à un instant donné (heure du Cameroun). */
public enum EtatOuverture {
    OUVERTE,
    FERMEE,
    /** Garde validée par l'administration en cours : ouverte quels que soient ses horaires. */
    DE_GARDE,
    /** L'officine n'a pas renseigné ses horaires. */
    INCONNU
}
