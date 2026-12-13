package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Medicament;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
class MedicamentRepositoryAdapter implements MedicamentRepositoryPort {

    private final MedicamentR2dbcRepository repository;

    MedicamentRepositoryAdapter(MedicamentR2dbcRepository repository) {
        this.repository = repository;
    }

    @Override
    public Mono<Medicament> findById(Long id) {
        return repository.findById(id).cast(Medicament.class);
    }

    @Override
    public Mono<Medicament> save(Medicament objet) {
        return repository.save(Entites.versEntite(objet, MedicamentEntity.class, MedicamentEntity::new)).cast(Medicament.class);
    }

    @Override
    public Flux<Medicament> findAll() {
        return repository.findAll().cast(Medicament.class);
    }

    @Override
    public Flux<Medicament> findAllById(Iterable<Long> ids) {
        return repository.findAllById(ids).cast(Medicament.class);
    }

    @Override
    public Flux<Medicament> findByPharmacieId(Long pharmacieId) {
        return repository.findByPharmacieIdOrderByDenomination(pharmacieId).cast(Medicament.class);
    }

    @Override
    public Mono<Void> delete(Medicament medicament) {
        return repository.deleteById(medicament.getId());
    }
}
