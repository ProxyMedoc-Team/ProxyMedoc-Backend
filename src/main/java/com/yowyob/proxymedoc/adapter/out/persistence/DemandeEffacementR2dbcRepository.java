package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

interface DemandeEffacementR2dbcRepository extends ReactiveCrudRepository<DemandeEffacementEntity, Long> {

    Flux<DemandeEffacementEntity> findByPatientIdOrderByCreeLeDescIdDesc(Long patientId);

    @Query("SELECT * FROM demande_effacement ORDER BY cree_le, id LIMIT :limite OFFSET :decalage")
    Flux<DemandeEffacementEntity> page(int limite, long decalage);

    @Query("SELECT * FROM demande_effacement WHERE statut = :statut ORDER BY cree_le, id LIMIT :limite OFFSET :decalage")
    Flux<DemandeEffacementEntity> pageParStatut(String statut, int limite, long decalage);

    @Query("SELECT COUNT(*) FROM demande_effacement WHERE statut = :statut")
    Mono<Long> countByStatut(String statut);
}
