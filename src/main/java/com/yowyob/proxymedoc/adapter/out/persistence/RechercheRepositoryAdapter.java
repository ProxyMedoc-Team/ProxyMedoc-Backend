package com.yowyob.proxymedoc.adapter.out.persistence;

import java.time.LocalDateTime;
import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.RechercheRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Recherche;
import reactor.core.publisher.Mono;

@Repository
class RechercheRepositoryAdapter implements RechercheRepositoryPort {

    private final RechercheR2dbcRepository repository;

    RechercheRepositoryAdapter(RechercheR2dbcRepository repository) {
        this.repository = repository;
    }

    @Override
    public Mono<Recherche> save(Recherche objet) {
        return repository.save(Entites.versEntite(objet, RechercheEntity.class, RechercheEntity::new)).cast(Recherche.class);
    }

    @Override
    public Mono<Long> countByDateRechercheAfter(LocalDateTime date) {
        return repository.countByDateRechercheAfter(date);
    }
}
