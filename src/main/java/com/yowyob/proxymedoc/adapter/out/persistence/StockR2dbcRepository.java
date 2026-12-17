package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

interface StockR2dbcRepository extends ReactiveCrudRepository<StockEntity, Long> {

    Mono<StockEntity> findByMedicamentIdAndPharmacieId(Long medicamentId, Long pharmacieId);
    Flux<StockEntity> findByPharmacieId(Long pharmacieId);
    Flux<StockEntity> findByQuantiteDisponibleGreaterThan(Integer quantite);

    /** Offres réellement disponibles : le stock physique moins les réservations actives. */
    @Query("SELECT * FROM stock WHERE quantite_disponible - quantite_bloquee > 0")
    Flux<StockEntity> findDisponibles();
}
