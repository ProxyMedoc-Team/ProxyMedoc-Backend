package com.yowyob.proxymedoc.application.port.out;

import java.time.LocalDate;
import java.util.Collection;
import com.yowyob.proxymedoc.domain.model.Reservation;
import com.yowyob.proxymedoc.domain.model.StatutReservation;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface ReservationRepositoryPort {
    Mono<Reservation> findById(Long id);
    Flux<Reservation> findAll();
    /** Les plus récentes d'abord. */
    Flux<Reservation> findByPatientId(Long patientId);
    /** Les plus récentes d'abord. */
    Flux<Reservation> findByPharmacieId(Long pharmacieId);
    Flux<Reservation> findByStatutInAndDateExpirationBefore(Collection<StatutReservation> statuts, LocalDate date);
    Mono<Boolean> existsByMedicamentId(Long medicamentId);
    Mono<Long> countByDateReservationAfter(LocalDate date);
    Mono<Reservation> save(Reservation reservation);
}
