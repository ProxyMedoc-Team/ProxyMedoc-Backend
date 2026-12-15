package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.NotificationRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Notification;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
class NotificationRepositoryAdapter implements NotificationRepositoryPort {

    private final NotificationR2dbcRepository repository;

    NotificationRepositoryAdapter(NotificationR2dbcRepository repository) {
        this.repository = repository;
    }

    @Override
    public Mono<Notification> findById(Long id) {
        return repository.findById(id).cast(Notification.class);
    }

    @Override
    public Mono<Notification> save(Notification objet) {
        return repository.save(Entites.versEntite(objet, NotificationEntity.class, NotificationEntity::new)).cast(Notification.class);
    }

    @Override
    public Flux<Notification> findByDestinataireId(Long destinataireId) {
        return repository.findByDestinataireIdOrderByDateEnvoiDescIdDesc(destinataireId).cast(Notification.class);
    }

    @Override
    public Flux<Notification> findNonLues(Long destinataireId) {
        return repository.findByDestinataireIdAndEstLueFalse(destinataireId).cast(Notification.class);
    }

    @Override
    public Mono<Long> countNonLues(Long destinataireId) {
        return repository.countByDestinataireIdAndEstLueFalse(destinataireId);
    }
}
