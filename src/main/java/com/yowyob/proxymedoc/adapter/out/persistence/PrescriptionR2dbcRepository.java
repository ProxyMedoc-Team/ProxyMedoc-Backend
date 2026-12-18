package com.yowyob.proxymedoc.adapter.out.persistence;

import java.time.LocalDate;
import java.util.Collection;
import java.util.UUID;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

interface PrescriptionR2dbcRepository extends ReactiveCrudRepository<PrescriptionEntity, UUID> {

    Flux<PrescriptionEntity> findByMedecinIdOrderByDateCreationDesc(Long medecinId);
    Flux<PrescriptionEntity> findByPatientIdOrderByDateCreationDesc(Long patientId);
    Mono<PrescriptionEntity> findByOrdonnancePapierId(Long ordonnancePapierId);
    Flux<PrescriptionEntity> findByOrdonnancePapierIdIn(Collection<Long> ordonnancePapierIds);

    @Query("SELECT * FROM prescription WHERE statut = 'EMISE' AND date_expiration < :date")
    Flux<PrescriptionEntity> findEmisesExpireesAvant(LocalDate date);
}
