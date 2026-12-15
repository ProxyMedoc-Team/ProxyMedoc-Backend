package com.yowyob.proxymedoc.application.port.out;

import com.yowyob.proxymedoc.domain.model.Stock;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface StockRepositoryPort {
    Mono<Stock> findById(Long id);
    Mono<Stock> findByMedicamentIdAndPharmacieId(Long medicamentId, Long pharmacieId);
    Flux<Stock> findByPharmacieId(Long pharmacieId);
    /** Stocks dont la quantité est strictement positive. */
    Flux<Stock> findEnStock();
    Mono<Stock> save(Stock stock);
    Mono<Void> delete(Stock stock);
}
