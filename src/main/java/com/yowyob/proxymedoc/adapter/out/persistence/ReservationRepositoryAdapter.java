package com.yowyob.proxymedoc.adapter.out.persistence;

import java.time.LocalDate;
import java.util.Collection;
import com.yowyob.proxymedoc.domain.model.StatutReservation;
import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.ReservationRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Reservation;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
class ReservationRepositoryAdapter implements ReservationRepositoryPort {

    private final ReservationR2dbcRepository repository;

    ReservationRepositoryAdapter(ReservationR2dbcRepository repository) {
        this.repository = repository;
    }

    @Override
    public Mono<Reservation> findById(Long id) {
        return repository.findById(id).cast(Reservation.class);
    }

    @Override
    public Mono<Reservation> save(Reservation objet) {
        return repository.save(Entites.versEntite(objet, ReservationEntity.class, ReservationEntity::new)).cast(Reservation.class);
    }

    @Override
    public Flux<Reservation> findAll() {
        return repository.findAll().cast(Reservation.class);
    }

    @Override
    public Flux<Reservation> findByPatientId(Long patientId) {
        return repository.findByPatientIdOrderByDateReservationDescIdDesc(patientId).cast(Reservation.class);
    }

    @Override
    public Flux<Reservation> findByPharmacieId(Long pharmacieId) {
        return repository.findByPharmacieIdOrderByDateReservationDescIdDesc(pharmacieId).cast(Reservation.class);
    }

    @Override
    public Flux<Reservation> findByStatutInAndDateExpirationBefore(Collection<StatutReservation> statuts, LocalDate date) {
        return repository.findActivesExpirees(statuts.stream().map(Enum::name).toList(), date).cast(Reservation.class);
    }

    @Override
    public Mono<Boolean> existsByMedicamentId(Long medicamentId) {
        return repository.existsByMedicamentId(medicamentId);
    }

    @Override
    public Mono<Long> countByDateReservationAfter(LocalDate date) {
        return repository.countByDateReservationAfter(date);
    }
}
