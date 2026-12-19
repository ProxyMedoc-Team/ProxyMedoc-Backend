package com.yowyob.proxymedoc.domain.model;

/** PHA-03 : une garde déclarée par l'officine ne compte qu'une fois VALIDEE par l'administration. */
public enum StatutGarde {
    EN_ATTENTE,
    VALIDEE,
    REJETEE,
    ANNULEE
}
