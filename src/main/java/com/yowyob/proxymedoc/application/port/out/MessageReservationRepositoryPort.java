package com.yowyob.proxymedoc.application.port.out;

import com.yowyob.proxymedoc.domain.model.MessageReservation;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Messages patient–officine (MSG-01). */
public interface MessageReservationRepositoryPort {

    Mono<MessageReservation> save(MessageReservation message);

    /** Dans l'ordre d'écriture. */
    Flux<MessageReservation> deLaReservation(Long reservationId);
}
