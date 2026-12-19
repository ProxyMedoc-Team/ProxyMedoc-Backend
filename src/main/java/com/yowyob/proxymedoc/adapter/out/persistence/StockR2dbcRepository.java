package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

interface StockR2dbcRepository extends ReactiveCrudRepository<StockEntity, Long> {

    Mono<StockEntity> findByMedicamentIdAndPharmacieId(Long medicamentId, Long pharmacieId);

    Flux<StockEntity> findByPharmacieId(Long pharmacieId);

    /** Offres réservables : actives, publiées, délivrables, avec du disponible (physique − bloqué). */
    @Query("SELECT * FROM stock WHERE active AND publiee AND delivrable AND quantite_disponible > quantite_bloquee")
    Flux<StockEntity> findReservables();
}
