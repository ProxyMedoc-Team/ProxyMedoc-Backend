package com.yowyob.proxymedoc.adapter.out.persistence;

import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
class PharmacieRepositoryAdapter implements PharmacieRepositoryPort {

    private final PharmacieR2dbcRepository repository;

    PharmacieRepositoryAdapter(PharmacieR2dbcRepository repository) {
        this.repository = repository;
    }

    @Override
    public Mono<Pharmacie> findById(Long id) {
        return repository.findById(id).cast(Pharmacie.class);
    }

    @Override
    public Mono<Pharmacie> save(Pharmacie objet) {
        return repository.save(Entites.versEntite(objet, PharmacieEntity.class, PharmacieEntity::new)).cast(Pharmacie.class);
    }

    @Override
    public Flux<Pharmacie> findAll() {
        return repository.findAll().cast(Pharmacie.class);
    }

    @Override
    public Flux<Pharmacie> findAllById(Iterable<Long> ids) {
        return repository.findAllById(ids).cast(Pharmacie.class);
    }

    @Override
    public Flux<Pharmacie> findByStatut(StatutPharmacie statut) {
        return repository.findByStatutOrderByNom(statut.name()).cast(Pharmacie.class);
    }

    @Override
    public Mono<Long> count() {
        return repository.count();
    }

    @Override
    public Mono<Long> countByStatut(StatutPharmacie statut) {
        return repository.countByStatut(statut.name());
    }
}
