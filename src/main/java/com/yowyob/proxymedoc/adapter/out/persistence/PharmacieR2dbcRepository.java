package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Les statuts et rôles sont stockés sous forme de texte (nom de l'énumération). */
interface PharmacieR2dbcRepository extends ReactiveCrudRepository<PharmacieEntity, Long> {

    @Query("SELECT * FROM pharmacie WHERE statut = :statut ORDER BY nom")
    Flux<PharmacieEntity> findByStatutOrderByNom(String statut);
    @Query("SELECT COUNT(*) FROM pharmacie WHERE statut = :statut")
    Mono<Long> countByStatut(String statut);

    /** File d'attente de l'admin : les plus anciennes demandes d'abord. */
    @Query("SELECT * FROM pharmacie WHERE statut = :statut ORDER BY date_creation NULLS FIRST, id LIMIT :limite OFFSET :decalage")
    Flux<PharmacieEntity> pageParStatut(String statut, int limite, long decalage);

    @Query("SELECT * FROM pharmacie WHERE demandeur_id = :demandeurId ORDER BY date_creation DESC, id DESC")
    Flux<PharmacieEntity> parDemandeur(Long demandeurId);

    @Query("SELECT * FROM pharmacie ORDER BY date_creation NULLS FIRST, id LIMIT :limite OFFSET :decalage")
    Flux<PharmacieEntity> page(int limite, long decalage);

    // TEC-02 : mêmes pages dans l'ordre inverse (?tri=date ou -date).
    @Query("SELECT * FROM pharmacie WHERE statut = :statut ORDER BY date_creation DESC NULLS LAST, id DESC LIMIT :limite OFFSET :decalage")
    Flux<PharmacieEntity> pageParStatutInverse(String statut, int limite, long decalage);

    @Query("SELECT * FROM pharmacie ORDER BY date_creation DESC NULLS LAST, id DESC LIMIT :limite OFFSET :decalage")
    Flux<PharmacieEntity> pageInverse(int limite, long decalage);
}
