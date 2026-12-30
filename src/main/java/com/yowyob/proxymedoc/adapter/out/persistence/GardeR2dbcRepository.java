package com.yowyob.proxymedoc.adapter.out.persistence;

import java.time.LocalDateTime;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

interface GardeR2dbcRepository extends ReactiveCrudRepository<GardeEntity, Long> {

    Flux<GardeEntity> findByPharmacieIdOrderByDebutDesc(Long pharmacieId);

    /** Gardes d'un statut donné qui chevauchent [debut, fin[. */
    @Query("SELECT * FROM garde WHERE statut = :statut AND debut < :fin AND fin > :debut ORDER BY debut, id")
    Flux<GardeEntity> chevauchant(String statut, LocalDateTime debut, LocalDateTime fin);

    // Statut passé en texte : la conversion automatique vers l'énumération ne sait pas l'encoder.
    @Query("SELECT * FROM garde WHERE statut = :statut ORDER BY date_demande DESC, id DESC LIMIT :limite OFFSET :decalage")
    Flux<GardeEntity> pageParStatut(String statut, int limite, long decalage);

    @Query("SELECT * FROM garde ORDER BY date_demande DESC, id DESC LIMIT :limite OFFSET :decalage")
    Flux<GardeEntity> page(int limite, long decalage);

    @Query("SELECT COUNT(*) FROM garde WHERE statut = :statut")
    Mono<Long> compterParStatut(String statut);

    // TEC-02 : mêmes pages dans l'ordre inverse (?tri=date ou -date).
    @Query("SELECT * FROM garde WHERE statut = :statut ORDER BY date_demande, id LIMIT :limite OFFSET :decalage")
    Flux<GardeEntity> pageParStatutInverse(String statut, int limite, long decalage);

    @Query("SELECT * FROM garde ORDER BY date_demande, id LIMIT :limite OFFSET :decalage")
    Flux<GardeEntity> pageInverse(int limite, long decalage);
}
