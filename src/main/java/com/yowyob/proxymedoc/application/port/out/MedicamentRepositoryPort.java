package com.yowyob.proxymedoc.application.port.out;

import com.yowyob.proxymedoc.domain.model.Medicament;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface MedicamentRepositoryPort {
    Mono<Medicament> findById(Long id);
    Flux<Medicament> findAll();
    Flux<Medicament> findAllById(Iterable<Long> ids);
    /** Catalogue d'une pharmacie, trié par dénomination. */
    Flux<Medicament> findByPharmacieId(Long pharmacieId);
    Mono<Medicament> save(Medicament medicament);
    Mono<Void> delete(Medicament medicament);
}
