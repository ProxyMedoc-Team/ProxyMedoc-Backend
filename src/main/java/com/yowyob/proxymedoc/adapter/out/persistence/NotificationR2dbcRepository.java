package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

interface NotificationR2dbcRepository extends ReactiveCrudRepository<NotificationEntity, Long> {

    Flux<NotificationEntity> findByDestinataireIdOrderByDateEnvoiDescIdDesc(Long destinataireId);
    Flux<NotificationEntity> findByDestinataireIdAndEstLueFalse(Long destinataireId);
    Mono<Long> countByDestinataireIdAndEstLueFalse(Long destinataireId);
}
