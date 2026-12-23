package com.yowyob.proxymedoc.adapter.out.persistence;

import java.time.LocalDateTime;
import org.springframework.data.r2dbc.repository.Modifying;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

interface AlerteDisponibiliteR2dbcRepository extends ReactiveCrudRepository<AlerteDisponibiliteEntity, Long> {

    @Query("SELECT * FROM alerte_disponibilite WHERE patient_id = :patientId AND supprimee_le IS NULL ORDER BY cree_le DESC, id DESC")
    Flux<AlerteDisponibiliteEntity> duPatient(Long patientId);

    @Query("""
            SELECT COUNT(*) FROM alerte_disponibilite
             WHERE patient_id = :patientId AND declenchee_le IS NULL AND supprimee_le IS NULL AND expire_le > :maintenant
            """)
    Mono<Long> nombreActives(Long patientId, LocalDateTime maintenant);

    @Query("""
            SELECT COUNT(*) > 0 FROM alerte_disponibilite
             WHERE patient_id = :patientId AND denomination = :denomination AND dosage = :dosage AND forme = :forme
               AND declenchee_le IS NULL AND supprimee_le IS NULL AND expire_le > :maintenant
            """)
    Mono<Boolean> existeEnAttente(Long patientId, String denomination, String dosage, String forme,
                                  LocalDateTime maintenant);

    @Modifying
    @Query("""
            UPDATE alerte_disponibilite SET supprimee_le = :maintenant
             WHERE patient_id = :patientId AND denomination = :denomination AND dosage = :dosage AND forme = :forme
               AND declenchee_le IS NULL AND supprimee_le IS NULL AND expire_le <= :maintenant
            """)
    Mono<Long> clorerExpirees(Long patientId, String denomination, String dosage, String forme, LocalDateTime maintenant);

    @Query("""
            SELECT * FROM alerte_disponibilite
             WHERE denomination = :denomination AND dosage = :dosage AND forme = :forme
               AND declenchee_le IS NULL AND supprimee_le IS NULL AND expire_le > :maintenant
             ORDER BY id
            """)
    Flux<AlerteDisponibiliteEntity> enAttentePour(String denomination, String dosage, String forme, LocalDateTime maintenant);

    @Modifying
    @Query("""
            UPDATE alerte_disponibilite SET declenchee_le = :maintenant, pharmacie_id = :pharmacieId
             WHERE id = :id AND declenchee_le IS NULL AND supprimee_le IS NULL AND expire_le > :maintenant
            """)
    Mono<Long> declencher(Long id, Long pharmacieId, LocalDateTime maintenant);

    @Modifying
    @Query("""
            UPDATE alerte_disponibilite SET supprimee_le = :maintenant
             WHERE id = :id AND patient_id = :patientId AND supprimee_le IS NULL
            """)
    Mono<Long> supprimer(Long id, Long patientId, LocalDateTime maintenant);
}
