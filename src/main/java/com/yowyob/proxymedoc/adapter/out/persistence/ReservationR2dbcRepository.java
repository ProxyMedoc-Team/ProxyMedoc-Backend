package com.yowyob.proxymedoc.adapter.out.persistence;

import java.time.LocalDate;
import java.util.Collection;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

interface ReservationR2dbcRepository extends ReactiveCrudRepository<ReservationEntity, Long> {

    Flux<ReservationEntity> findByPatientIdOrderByDateReservationDescIdDesc(Long patientId);
    Flux<ReservationEntity> findByPharmacieIdOrderByDateReservationDescIdDesc(Long pharmacieId);

    @Query("SELECT * FROM reservation WHERE statut IN (:statuts) AND date_expiration < :date")
    Flux<ReservationEntity> findActivesExpirees(Collection<String> statuts, LocalDate date);

    Mono<Boolean> existsByMedicamentId(Long medicamentId);
    Mono<Long> countByDateReservationAfter(LocalDate date);
}
