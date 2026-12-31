package com.yowyob.proxymedoc.application.port.out;

import com.yowyob.proxymedoc.domain.model.LigneReservation;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface LigneReservationRepositoryPort {

    Mono<LigneReservation> save(LigneReservation ligne);

    Flux<LigneReservation> parReservation(Long reservationId);
}
