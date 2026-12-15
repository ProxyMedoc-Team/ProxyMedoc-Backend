package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Les statuts et rôles sont stockés sous forme de texte (nom de l'énumération). */
interface UtilisateurR2dbcRepository extends ReactiveCrudRepository<UtilisateurEntity, Long> {

    Mono<UtilisateurEntity> findByKernelSubject(String kernelSubject);
    Mono<UtilisateurEntity> findByEmail(String email);
    @Query("SELECT * FROM utilisateur WHERE role = :role")
    Flux<UtilisateurEntity> findByRole(String role);
    Flux<UtilisateurEntity> findByPharmacieId(Long pharmacieId);
    @Query("SELECT COUNT(*) FROM utilisateur WHERE role = :role")
    Mono<Long> countByRole(String role);
}
