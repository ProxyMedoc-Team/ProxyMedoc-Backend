package com.yowyob.proxymedoc.adapter.out.persistence;

import java.util.Collection;
import java.util.UUID;
import org.springframework.data.r2dbc.repository.Modifying;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

interface LignePrescriptionR2dbcRepository extends ReactiveCrudRepository<LignePrescriptionEntity, Long> {

    Flux<LignePrescriptionEntity> findByPrescriptionIdOrderByOrdre(UUID prescriptionId);

    @Query("SELECT * FROM ligne_prescription WHERE prescription_id IN (:ids) ORDER BY prescription_id, ordre")
    Flux<LignePrescriptionEntity> findByPrescriptionIds(Collection<UUID> ids);

    @Modifying
    @Query("DELETE FROM ligne_prescription WHERE prescription_id = :prescriptionId")
    Mono<Long> deleteByPrescriptionId(UUID prescriptionId);
}
