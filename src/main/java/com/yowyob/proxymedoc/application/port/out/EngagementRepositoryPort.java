package com.yowyob.proxymedoc.application.port.out;

import java.util.UUID;
import reactor.core.publisher.Mono;

/**
 * Quantités engagées et délivrées par ligne et par officine (ORD-07). Chaque opération est une
 * mise à jour conditionnelle atomique : {@code false} si elle violerait l'invariant I2
 * ({@code engagé + délivré ≤ prescrit}) ou s'il n'y a pas assez d'engagé à consommer.
 */
public interface EngagementRepositoryPort {

    Mono<Boolean> engager(Long ligneId, Long pharmacieId, int quantite);
    Mono<Boolean> desengager(Long ligneId, Long pharmacieId, int quantite);
    /** Transforme de l'engagé en délivré. */
    Mono<Boolean> delivrer(Long ligneId, Long pharmacieId, int quantite);
    /** Vrai si l'officine a encore des quantités engagées (réservations ouvertes) sur la prescription. */
    Mono<Boolean> aDesEngagements(UUID prescriptionId, Long pharmacieId);
}
