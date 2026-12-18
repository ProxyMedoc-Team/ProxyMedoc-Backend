package com.yowyob.proxymedoc.application.port.out;

import java.util.UUID;
import com.yowyob.proxymedoc.domain.model.Partage;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface PartageRepositoryPort {

    /** Le partage actif de la prescription, ou vide (au plus un, invariant I5). */
    Mono<Partage> findActif(UUID prescriptionId);
    Flux<Partage> findActifs(Iterable<UUID> prescriptionIds);
    Flux<Partage> findActifsParPharmacie(Long pharmacieId);
    Mono<Partage> save(Partage partage);
}
