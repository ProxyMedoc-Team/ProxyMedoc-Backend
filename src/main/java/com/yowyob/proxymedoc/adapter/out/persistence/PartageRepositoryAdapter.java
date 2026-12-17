package com.yowyob.proxymedoc.adapter.out.persistence;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.PartageRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Partage;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
class PartageRepositoryAdapter implements PartageRepositoryPort {

    private final PartageR2dbcRepository repository;

    PartageRepositoryAdapter(PartageR2dbcRepository repository) {
        this.repository = repository;
    }

    @Override
    public Mono<Partage> findActif(UUID prescriptionId) {
        return repository.findActif(prescriptionId).cast(Partage.class);
    }

    @Override
    public Flux<Partage> findActifs(Iterable<UUID> prescriptionIds) {
        List<UUID> ids = new ArrayList<>();
        prescriptionIds.forEach(ids::add);
        return ids.isEmpty() ? Flux.empty() : repository.findActifs(ids).cast(Partage.class);
    }

    @Override
    public Flux<Partage> findActifsParPharmacie(Long pharmacieId) {
        return repository.findActifsParPharmacie(pharmacieId).cast(Partage.class);
    }

    @Override
    public Mono<Partage> save(Partage partage) {
        return repository.save(Entites.versEntite(partage, PartageEntity.class, PartageEntity::new)).cast(Partage.class);
    }
}
