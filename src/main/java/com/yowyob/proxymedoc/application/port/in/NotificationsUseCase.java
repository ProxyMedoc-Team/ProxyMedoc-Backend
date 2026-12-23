package com.yowyob.proxymedoc.application.port.in;

import com.yowyob.proxymedoc.application.port.out.BoiteReceptionPort.Lecteur;
import com.yowyob.proxymedoc.domain.model.NotificationRecue;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.SignalNotification;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Boîte de réception (NOT-02) et temps réel (NOT-03) de l'utilisateur connecté. */
public interface NotificationsUseCase {

    /** Les plus récentes d'abord ; seulement les non lues si demandé. */
    Mono<Page<NotificationRecue>> mesNotifications(Lecteur lecteur, boolean nonLuesSeulement, Pagination pagination);

    Mono<Long> nombreNonLues(Lecteur lecteur);

    /** {@code true} aussi si elle était déjà lue ; {@code false} si elle n'existe pas ou appartient à un autre compte. */
    Mono<Boolean> marquerLue(Lecteur lecteur, String id);

    Mono<Long> marquerToutesLues(Lecteur lecteur);

    /** Signaux « nouvelle notification » de ce compte, tant que la connexion reste ouverte. */
    Flux<SignalNotification> flux(Lecteur lecteur);
}
