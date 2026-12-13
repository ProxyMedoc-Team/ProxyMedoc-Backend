package com.yowyob.proxymedoc.application.port.out;

import com.yowyob.proxymedoc.domain.model.Ordonnance;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface OrdonnanceRepositoryPort {
    Mono<Ordonnance> findById(Long id);
    /** Les plus récentes d'abord. */
    Flux<Ordonnance> findByPatientId(Long patientId);
    /** Les plus récentes d'abord. */
    Flux<Ordonnance> findByPharmacieId(Long pharmacieId);
    Mono<Ordonnance> save(Ordonnance ordonnance);
}
