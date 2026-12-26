package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;

interface MessageReservationR2dbcRepository extends ReactiveCrudRepository<MessageReservationEntity, Long> {

    Flux<MessageReservationEntity> findByReservationIdOrderByCreeLeAscIdAsc(Long reservationId);
}
