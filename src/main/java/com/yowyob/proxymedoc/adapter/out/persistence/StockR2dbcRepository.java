package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

interface StockR2dbcRepository extends ReactiveCrudRepository<StockEntity, Long> {

    Mono<StockEntity> findByMedicamentIdAndPharmacieId(Long medicamentId, Long pharmacieId);
    Flux<StockEntity> findByPharmacieId(Long pharmacieId);
    Flux<StockEntity> findByQuantiteDisponibleGreaterThan(Integer quantite);
}
