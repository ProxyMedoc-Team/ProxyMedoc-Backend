package com.yowyob.proxymedoc.adapter.out.persistence;

import java.util.Collection;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

interface PlageHoraireR2dbcRepository extends ReactiveCrudRepository<PlageHoraireEntity, Long> {

    Flux<PlageHoraireEntity> findByPharmacieIdOrderByJourAscOuvertureAsc(Long pharmacieId);

    Flux<PlageHoraireEntity> findByPharmacieIdIn(Collection<Long> pharmacieIds);

    Mono<Void> deleteByPharmacieId(Long pharmacieId);
}
