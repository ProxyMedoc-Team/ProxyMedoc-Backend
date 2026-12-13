package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Stock;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
class StockRepositoryAdapter implements StockRepositoryPort {

    private final StockR2dbcRepository repository;

    StockRepositoryAdapter(StockR2dbcRepository repository) {
        this.repository = repository;
    }

    @Override
    public Mono<Stock> findById(Long id) {
        return repository.findById(id).cast(Stock.class);
    }

    @Override
    public Mono<Stock> save(Stock objet) {
        return repository.save(Entites.versEntite(objet, StockEntity.class, StockEntity::new)).cast(Stock.class);
    }

    @Override
    public Mono<Stock> findByMedicamentIdAndPharmacieId(Long medicamentId, Long pharmacieId) {
        return repository.findByMedicamentIdAndPharmacieId(medicamentId, pharmacieId).cast(Stock.class);
    }

    @Override
    public Flux<Stock> findByPharmacieId(Long pharmacieId) {
        return repository.findByPharmacieId(pharmacieId).cast(Stock.class);
    }

    @Override
    public Flux<Stock> findEnStock() {
        return repository.findByQuantiteDisponibleGreaterThan(0).cast(Stock.class);
    }

    @Override
    public Mono<Void> delete(Stock stock) {
        return repository.deleteById(stock.getId());
    }
}
