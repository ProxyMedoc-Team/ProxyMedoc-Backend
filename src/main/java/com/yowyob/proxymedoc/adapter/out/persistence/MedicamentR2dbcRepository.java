package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

interface MedicamentR2dbcRepository extends ReactiveCrudRepository<MedicamentEntity, Long> {

    Flux<MedicamentEntity> findByPharmacieIdOrderByDenomination(Long pharmacieId);
}
