package com.yowyob.proxymedoc.application.port.out;

import java.time.Instant;

/** Filtres applicables au journal d'audit, avec le périmètre obligatoire du lecteur. */
public record CriteresAudit(
        String acteurId,
        String objetId,
        Instant du,
        Instant au,
        String contexteType,
        String contexteId) {
}
