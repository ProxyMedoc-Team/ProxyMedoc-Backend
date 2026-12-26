package com.yowyob.proxymedoc.application.port.in;

import reactor.core.publisher.Mono;

/** Distribution des événements de l'outbox à leurs abonnés (NOT-01). */
public interface DistributionEvenementsUseCase {

    /** Distribue un lot d'événements dus ; renvoie le nombre d'événements traités avec succès. */
    Mono<Long> distribuerLot();
}
