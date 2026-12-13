package com.yowyob.proxymedoc.application.port.out;

import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface PharmacieRepositoryPort {
    Mono<Pharmacie> findById(Long id);
    Flux<Pharmacie> findAll();
    Flux<Pharmacie> findAllById(Iterable<Long> ids);
    Flux<Pharmacie> findByStatut(StatutPharmacie statut);
    Mono<Long> count();
    Mono<Long> countByStatut(StatutPharmacie statut);
    Mono<Pharmacie> save(Pharmacie pharmacie);
}
