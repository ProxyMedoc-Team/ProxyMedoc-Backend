package com.yowyob.proxymedoc.application.port.in;

import com.yowyob.proxymedoc.domain.model.Notification;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Notifications de l'utilisateur connecté (cloche). */
public interface NotificationsUseCase {

    Flux<Notification> mesNotifications(Utilisateur user);

    Mono<Long> nombreNonLues(Utilisateur user);

    /** false si la notification n'existe pas ou n'appartient pas à l'utilisateur. */
    Mono<Boolean> marquerLue(Long id, Utilisateur user);

    Mono<Long> marquerToutesLues(Utilisateur user);
}
