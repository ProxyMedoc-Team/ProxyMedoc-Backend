package com.yowyob.proxymedoc.adapter.out.persistence;

import java.util.Collection;
import java.util.UUID;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

interface PartageR2dbcRepository extends ReactiveCrudRepository<PartageEntity, Long> {

    @Query("SELECT * FROM partage_prescription WHERE prescription_id = :prescriptionId AND statut = 'ACTIF'")
    Mono<PartageEntity> findActif(UUID prescriptionId);

    @Query("SELECT * FROM partage_prescription WHERE prescription_id IN (:ids) AND statut = 'ACTIF'")
    Flux<PartageEntity> findActifs(Collection<UUID> ids);

    @Query("SELECT * FROM partage_prescription WHERE pharmacie_id = :pharmacieId AND statut = 'ACTIF' ORDER BY date_debut DESC")
    Flux<PartageEntity> findActifsParPharmacie(Long pharmacieId);
}
