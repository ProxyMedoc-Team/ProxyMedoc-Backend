package com.yowyob.proxymedoc.adapter.out.persistence;

import java.time.LocalDateTime;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Mono;

interface RechercheR2dbcRepository extends ReactiveCrudRepository<RechercheEntity, Long> {

    Mono<Long> countByDateRechercheAfter(LocalDateTime date);
}
