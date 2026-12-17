package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Stock;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
class StockRepositoryAdapter implements StockRepositoryPort {

    private final StockR2dbcRepository repository;
    private final DatabaseClient db;

    StockRepositoryAdapter(StockR2dbcRepository repository, DatabaseClient db) {
        this.repository = repository;
        this.db = db;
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
        return repository.findDisponibles().cast(Stock.class);
    }

    @Override
    public Mono<Void> delete(Stock stock) {
        return repository.deleteById(stock.getId());
    }

    @Override
    public Mono<Boolean> bloquer(Long medicamentId, Long pharmacieId, int quantite) {
        // Mise à jour conditionnelle atomique : deux réservations simultanées ne peuvent pas
        // réserver la même dernière boîte. La condition est évaluée par PostgreSQL, pas en Java.
        return db.sql("""
                        UPDATE stock
                           SET quantite_bloquee = quantite_bloquee + :quantite,
                               date_maj = CURRENT_DATE,
                               version = version + 1
                         WHERE medicament_id = :medicamentId
                           AND pharmacie_id = :pharmacieId
                           AND quantite_disponible - quantite_bloquee >= :quantite
                        """)
                .bind("quantite", quantite)
                .bind("medicamentId", medicamentId)
                .bind("pharmacieId", pharmacieId)
                .fetch().rowsUpdated()
                .map(affectees -> affectees > 0);
    }

    @Override
    public Mono<Void> liberer(Long medicamentId, Long pharmacieId, int quantite) {
        return db.sql("""
                        UPDATE stock
                           SET quantite_bloquee = GREATEST(quantite_bloquee - :quantite, 0),
                               date_maj = CURRENT_DATE,
                               version = version + 1
                         WHERE medicament_id = :medicamentId
                           AND pharmacie_id = :pharmacieId
                        """)
                .bind("quantite", quantite)
                .bind("medicamentId", medicamentId)
                .bind("pharmacieId", pharmacieId)
                .fetch().rowsUpdated()
                .then();
    }

    @Override
    public Mono<Boolean> consommer(Long medicamentId, Long pharmacieId, int quantite) {
        return db.sql("""
                        UPDATE stock
                           SET quantite_disponible = quantite_disponible - :quantite,
                               quantite_bloquee = quantite_bloquee - :quantite,
                               date_maj = CURRENT_DATE,
                               version = version + 1
                         WHERE medicament_id = :medicamentId
                           AND pharmacie_id = :pharmacieId
                           AND quantite_bloquee >= :quantite
                           AND quantite_disponible >= :quantite
                        """)
                .bind("quantite", quantite)
                .bind("medicamentId", medicamentId)
                .bind("pharmacieId", pharmacieId)
                .fetch().rowsUpdated()
                .map(affectees -> affectees > 0);
    }
}
