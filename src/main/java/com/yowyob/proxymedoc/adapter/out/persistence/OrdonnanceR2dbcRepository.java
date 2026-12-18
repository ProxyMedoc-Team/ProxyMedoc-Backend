package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

interface OrdonnanceR2dbcRepository extends ReactiveCrudRepository<OrdonnanceEntity, Long> {

    Flux<OrdonnanceEntity> findByPatientIdOrderByDateEnvoiDesc(Long patientId);
    Flux<OrdonnanceEntity> findByPharmacieIdOrderByDateEnvoiDesc(Long pharmacieId);
    Mono<Boolean> existsByEmpreinte(String empreinte);
}
