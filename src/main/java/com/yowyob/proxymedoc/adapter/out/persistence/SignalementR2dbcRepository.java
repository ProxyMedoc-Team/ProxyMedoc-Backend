package com.yowyob.proxymedoc.adapter.out.persistence;

import java.time.LocalDateTime;
import org.springframework.data.r2dbc.repository.Modifying;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

interface SignalementR2dbcRepository extends ReactiveCrudRepository<SignalementEntity, Long> {

    Flux<SignalementEntity> findByPatientIdOrderByCreeLeDescIdDesc(Long patientId);

    @Query("""
            SELECT * FROM signalement WHERE pharmacie_id = :pharmacieId
             ORDER BY cree_le DESC, id DESC LIMIT :limite OFFSET :decalage
            """)
    Flux<SignalementEntity> page(Long pharmacieId, int limite, long decalage);

    @Query("""
            SELECT * FROM signalement WHERE pharmacie_id = :pharmacieId AND statut = :statut
             ORDER BY cree_le DESC, id DESC LIMIT :limite OFFSET :decalage
            """)
    Flux<SignalementEntity> pageParStatut(Long pharmacieId, String statut, int limite, long decalage);

    @Query("SELECT COUNT(*) FROM signalement WHERE pharmacie_id = :pharmacieId")
    Mono<Long> compter(Long pharmacieId);

    @Query("SELECT COUNT(*) FROM signalement WHERE pharmacie_id = :pharmacieId AND statut = :statut")
    Mono<Long> compterParStatut(Long pharmacieId, String statut);

    @Modifying
    @Query("""
            UPDATE signalement SET statut = 'TRAITE', reponse = :reponse, traite_par = :traitePar, traite_le = :traiteLe
             WHERE id = :id AND statut = 'OUVERT'
            """)
    Mono<Long> traiter(Long id, String reponse, Long traitePar, LocalDateTime traiteLe);

    // TEC-02 : mêmes pages dans l'ordre inverse (?tri=date ou -date).
    @Query("""
            SELECT * FROM signalement WHERE pharmacie_id = :pharmacieId
             ORDER BY cree_le, id LIMIT :limite OFFSET :decalage
            """)
    Flux<SignalementEntity> pageInverse(Long pharmacieId, int limite, long decalage);

    @Query("""
            SELECT * FROM signalement WHERE pharmacie_id = :pharmacieId AND statut = :statut
             ORDER BY cree_le, id LIMIT :limite OFFSET :decalage
            """)
    Flux<SignalementEntity> pageParStatutInverse(Long pharmacieId, String statut, int limite, long decalage);
}
