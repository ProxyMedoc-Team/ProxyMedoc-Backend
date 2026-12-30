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

    // TEC-02 : mêmes pages dans l'ordre inverse (?tri=date ou -date).
    @Query("SELECT * FROM demande_effacement ORDER BY cree_le DESC, id DESC LIMIT :limite OFFSET :decalage")
    Flux<DemandeEffacementEntity> pageInverse(int limite, long decalage);

    @Query("SELECT * FROM demande_effacement WHERE statut = :statut ORDER BY cree_le DESC, id DESC LIMIT :limite OFFSET :decalage")
    Flux<DemandeEffacementEntity> pageParStatutInverse(String statut, int limite, long decalage);
}
