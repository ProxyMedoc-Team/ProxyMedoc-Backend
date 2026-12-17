package com.yowyob.proxymedoc.adapter.out.evenements;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import reactor.core.publisher.Mono;

/**
 * Événements métier publiés dans l'application (Spring). Les abonnés ({@code @EventListener})
 * sont appelés au moment de la publication, avant la validation de la transaction en cours : ils
 * doivent donc rester idempotents. Une table d'événements (« outbox ») pourra remplacer cet
 * adaptateur sans changer les blocs qui publient.
 */
@Component
class SpringEvenementsAdapter implements EvenementsPort {

    private final ApplicationEventPublisher publisher;

    SpringEvenementsAdapter(ApplicationEventPublisher publisher) {
        this.publisher = publisher;
    }

    @Override
    public Mono<Void> publier(Object evenement) {
        return Mono.fromRunnable(() -> publisher.publishEvent(evenement));
    }
}
