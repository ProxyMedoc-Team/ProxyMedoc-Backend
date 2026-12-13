package com.yowyob.proxymedoc.application.port.out;

import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface UtilisateurRepositoryPort {
    Mono<Utilisateur> findById(Long id);
    Mono<Utilisateur> findByKernelSubject(String kernelSubject);
    Mono<Utilisateur> findByEmail(String email);
    Flux<Utilisateur> findAllById(Iterable<Long> ids);
    Flux<Utilisateur> findByRole(Role role);
    Flux<Utilisateur> findByPharmacieId(Long pharmacieId);
    Mono<Long> countByRole(Role role);
    Mono<Utilisateur> save(Utilisateur utilisateur);
}
