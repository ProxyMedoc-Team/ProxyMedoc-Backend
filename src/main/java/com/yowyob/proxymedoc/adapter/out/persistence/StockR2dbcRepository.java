package com.yowyob.proxymedoc.adapter.out.persistence;

import java.util.Collection;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

interface StockR2dbcRepository extends ReactiveCrudRepository<StockEntity, Long> {

    Mono<StockEntity> findByMedicamentIdAndPharmacieId(Long medicamentId, Long pharmacieId);

    Flux<StockEntity> findByPharmacieId(Long pharmacieId);

    /** Offres réservables : actives, publiées, délivrables, avec du disponible (physique − bloqué). */
    @Query("SELECT * FROM stock WHERE active AND publiee AND delivrable AND quantite_disponible > quantite_bloquee")
    Flux<StockEntity> findReservables();

    /**
     * REC-03 : offres réservables des officines validées dont la dénomination normalisée (sans
     * accents ni majuscules, espaces réduits) est l'une de celles demandées. L'expression est
     * celle de l'index idx_medicament_denomination_normalisee (changelog 008-rec03-couverture) : à garder identique.
     */
    @Query("""
            SELECT s.* FROM stock s
            JOIN medicament m ON m.id = s.medicament_id
            JOIN pharmacie p ON p.id = s.pharmacie_id
            WHERE s.active AND s.publiee AND s.delivrable AND s.quantite_disponible > s.quantite_bloquee
              AND p.statut = 'VALIDEE'
              AND btrim(regexp_replace(translate(lower(m.denomination), 'àáâãäåèéêëìíîïòóôõöùúûüýÿçñÀÁÂÃÄÅÈÉÊËÌÍÎÏÒÓÔÕÖÙÚÛÜÝŸÇÑ', 'aaaaaaeeeeiiiiooooouuuuyycnaaaaaaeeeeiiiiooooouuuuyycn'), '\\s+', ' ', 'g')) IN (:denominations)
            """)
    Flux<StockEntity> findReservablesValideesParDenominations(Collection<String> denominations);
}
