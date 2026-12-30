package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.domain.Pageable;
import org.springframework.data.r2dbc.repository.Modifying;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

interface NotificationR2dbcRepository extends ReactiveCrudRepository<NotificationEntity, Long> {

    Flux<NotificationEntity> findByDestinataireIdOrderByDateEnvoiDescIdDesc(Long destinataireId, Pageable page);

    Flux<NotificationEntity> findByDestinataireIdAndEstLueFalseOrderByDateEnvoiDescIdDesc(Long destinataireId,
                                                                                         Pageable page);

    Mono<Long> countByDestinataireId(Long destinataireId);

    Mono<Long> countByDestinataireIdAndEstLueFalse(Long destinataireId);

    /** Aussi quand elle est déjà lue (marquage idempotent) ; 0 si elle n'appartient pas à ce compte. */
    @Modifying
    @Query("UPDATE notification SET est_lue = TRUE WHERE id = :id AND destinataire_id = :destinataireId")
    Mono<Long> marquerLue(Long id, Long destinataireId);

    @Modifying
    @Query("UPDATE notification SET est_lue = TRUE WHERE destinataire_id = :destinataireId AND est_lue = FALSE")
    Mono<Long> marquerToutesLues(Long destinataireId);

    // TEC-02 : ?tri=date (les plus anciennes d'abord).
    Flux<NotificationEntity> findByDestinataireIdOrderByDateEnvoiAscIdAsc(Long destinataireId, Pageable page);

    Flux<NotificationEntity> findByDestinataireIdAndEstLueFalseOrderByDateEnvoiAscIdAsc(Long destinataireId,
                                                                                    Pageable page);
}
