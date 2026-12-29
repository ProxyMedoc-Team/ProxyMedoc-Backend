package com.yowyob.proxymedoc.domain.model;

/** Événement d'audit persisté et lié à l'événement précédent de la chaîne. */
public record EvenementAuditEnregistre(
        EvenementAudit evenement,
        String empreintePrecedente,
        String empreinte) {
}
