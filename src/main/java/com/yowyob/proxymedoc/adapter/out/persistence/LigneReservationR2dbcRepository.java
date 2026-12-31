package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;

interface LigneReservationR2dbcRepository extends ReactiveCrudRepository<LigneReservationEntity, Long> {

    Flux<LigneReservationEntity> findByReservationIdOrderById(Long reservationId);
}
