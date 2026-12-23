package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.MessageReservationRepositoryPort;
import com.yowyob.proxymedoc.domain.model.MessageReservation;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
class MessageReservationRepositoryAdapter implements MessageReservationRepositoryPort {

    private final MessageReservationR2dbcRepository repository;

    MessageReservationRepositoryAdapter(MessageReservationR2dbcRepository repository) {
        this.repository = repository;
    }

    @Override
    public Mono<MessageReservation> save(MessageReservation message) {
        return repository.save(Entites.versEntite(message, MessageReservationEntity.class, MessageReservationEntity::new))
                .cast(MessageReservation.class);
    }

    @Override
    public Flux<MessageReservation> deLaReservation(Long reservationId) {
        return repository.findByReservationIdOrderByCreeLeAscIdAsc(reservationId).cast(MessageReservation.class);
    }
}
