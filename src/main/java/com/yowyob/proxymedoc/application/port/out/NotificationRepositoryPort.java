package com.yowyob.proxymedoc.application.port.out;

import com.yowyob.proxymedoc.domain.model.Notification;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface NotificationRepositoryPort {
    Mono<Notification> findById(Long id);
    /** Les plus récentes d'abord. */
    Flux<Notification> findByDestinataireId(Long destinataireId);
    Flux<Notification> findNonLues(Long destinataireId);
    Mono<Long> countNonLues(Long destinataireId);
    Mono<Notification> save(Notification notification);
}
