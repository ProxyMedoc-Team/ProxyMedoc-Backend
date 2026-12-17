package com.yowyob.proxymedoc.application.port.out;

import reactor.core.publisher.Mono;

/**
 * Publication d'événements métier vers les autres blocs (ex. {@code PrescriptionCloturee} pour le
 * bloc Réservation). Un bloc prévient ceux qui dépendent de lui sans jamais les appeler.
 */
public interface EvenementsPort {

    Mono<Void> publier(Object evenement);
}
