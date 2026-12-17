package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.OrdonnanceRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Ordonnance;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
class OrdonnanceRepositoryAdapter implements OrdonnanceRepositoryPort {

    private final OrdonnanceR2dbcRepository repository;

    OrdonnanceRepositoryAdapter(OrdonnanceR2dbcRepository repository) {
        this.repository = repository;
    }

    @Override
    public Mono<Ordonnance> findById(Long id) {
        return repository.findById(id).cast(Ordonnance.class);
    }

    @Override
    public Mono<Ordonnance> save(Ordonnance objet) {
        return repository.save(Entites.versEntite(objet, OrdonnanceEntity.class, OrdonnanceEntity::new)).cast(Ordonnance.class);
    }

    @Override
    public Flux<Ordonnance> findByPatientId(Long patientId) {
        return repository.findByPatientIdOrderByDateEnvoiDesc(patientId).cast(Ordonnance.class);
    }

    @Override
    public Flux<Ordonnance> findByPharmacieId(Long pharmacieId) {
        return repository.findByPharmacieIdOrderByDateEnvoiDesc(pharmacieId).cast(Ordonnance.class);
    }

    @Override
    public Mono<Boolean> existsByEmpreinte(String empreinte) {
        return empreinte == null ? Mono.just(false) : repository.existsByEmpreinte(empreinte);
    }
}
