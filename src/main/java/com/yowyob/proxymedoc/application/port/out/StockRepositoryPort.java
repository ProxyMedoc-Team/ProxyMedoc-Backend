package com.yowyob.proxymedoc.application.port.out;

import com.yowyob.proxymedoc.domain.model.Stock;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface StockRepositoryPort {
    Mono<Stock> findById(Long id);
    Mono<Stock> findByMedicamentIdAndPharmacieId(Long medicamentId, Long pharmacieId);
    Flux<Stock> findByPharmacieId(Long pharmacieId);
    /** Stocks dont le disponible (quantité - bloqué) est strictement positif. */
    Flux<Stock> findEnStock();
    Mono<Stock> save(Stock stock);
    Mono<Void> delete(Stock stock);

    /**
     * Réserve atomiquement {@code quantite} unités pour une réservation. Retourne {@code false}
     * si le disponible est insuffisant (stock absent, épuisé ou déjà réservé entre-temps).
     */
    Mono<Boolean> bloquer(Long medicamentId, Long pharmacieId, int quantite);

    /** Libère atomiquement {@code quantite} unités précédemment bloquées (refus, annulation, expiration). */
    Mono<Void> liberer(Long medicamentId, Long pharmacieId, int quantite);

    /**
     * Retrait au comptoir : sort atomiquement {@code quantite} unités bloquées du stock physique
     * (stock et bloqué diminuent ensemble). Retourne {@code false} si le stock ne les contient plus.
     */
    Mono<Boolean> consommer(Long medicamentId, Long pharmacieId, int quantite);
}
