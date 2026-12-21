package com.yowyob.proxymedoc.adapter.out.persistence;

import java.time.LocalDate;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

interface HoraireExceptionR2dbcRepository extends ReactiveCrudRepository<HoraireExceptionEntity, Long> {

    Flux<HoraireExceptionEntity> findByPharmacieIdAndDateJourBetweenOrderByDateJourAsc(Long pharmacieId, LocalDate debut,
                                                                                       LocalDate fin);

    Flux<HoraireExceptionEntity> findByDateJour(LocalDate date);

    Mono<HoraireExceptionEntity> findByPharmacieIdAndDateJour(Long pharmacieId, LocalDate date);
}
