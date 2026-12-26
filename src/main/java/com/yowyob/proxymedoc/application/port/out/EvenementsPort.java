package com.yowyob.proxymedoc.application.port.out;

import com.yowyob.proxymedoc.domain.model.evenement.Evenement;
import reactor.core.publisher.Mono;

/**
 * Publication d'événements métier vers les autres blocs (NOT-01) : un bloc prévient ceux qui
 * dépendent de lui sans jamais les appeler (ex. {@code PrescriptionCloturee} pour le bloc
 * Réservation, toute notification pour le bloc 5).
 *
 * <p>L'événement est enregistré <b>dans la transaction de l'appelant</b> (outbox) : il n'est
 * distribué qu'une fois cette transaction validée, et disparaît si elle est annulée. Les types
 * acceptés sont ceux de {@code Evenements.TYPES}.
 */
public interface EvenementsPort {

    Mono<Void> publier(Evenement evenement);
}
