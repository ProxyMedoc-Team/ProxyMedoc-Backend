package com.yowyob.proxymedoc.application.service;

import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.yowyob.proxymedoc.application.port.in.NotificationsUseCase;
import com.yowyob.proxymedoc.application.port.out.NotificationRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Notification;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Service
public class NotificationService implements NotificationsUseCase {

    private final NotificationRepositoryPort notifications;

    public NotificationService(NotificationRepositoryPort notifications) {
        this.notifications = notifications;
    }

    @Override
    public Flux<Notification> mesNotifications(Utilisateur user) {
        return notifications.findByDestinataireId(user.getId());
    }

    @Override
    public Mono<Long> nombreNonLues(Utilisateur user) {
        return notifications.countNonLues(user.getId());
    }

    @Override
    @Transactional
    public Mono<Boolean> marquerLue(Long id, Utilisateur user) {
        return notifications.findById(id)
                .filter(n -> Objects.equals(n.getDestinataireId(), user.getId()))
                .flatMap(n -> {
                    n.setEstLue(true);
                    return notifications.save(n).thenReturn(true);
                })
                .defaultIfEmpty(false);
    }

    @Override
    @Transactional
    public Mono<Long> marquerToutesLues(Utilisateur user) {
        return notifications.findNonLues(user.getId())
                .concatMap(n -> {
                    n.setEstLue(true);
                    return notifications.save(n);
                })
                .count();
    }
}
