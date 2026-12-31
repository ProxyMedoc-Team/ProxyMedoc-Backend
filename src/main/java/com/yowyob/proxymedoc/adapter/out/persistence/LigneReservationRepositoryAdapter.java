package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.LigneReservationRepositoryPort;
import com.yowyob.proxymedoc.domain.model.LigneReservation;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
class LigneReservationRepositoryAdapter implements LigneReservationRepositoryPort {

    private final LigneReservationR2dbcRepository repository;

    LigneReservationRepositoryAdapter(LigneReservationR2dbcRepository repository) {
        this.repository = repository;
    }

    @Override
    public Mono<LigneReservation> save(LigneReservation ligne) {
        return repository.save(Entites.versEntite(ligne, LigneReservationEntity.class, LigneReservationEntity::new))
                .cast(LigneReservation.class);
    }

    @Override
    public Flux<LigneReservation> parReservation(Long reservationId) {
        return repository.findByReservationIdOrderById(reservationId).cast(LigneReservation.class);
    }
}
