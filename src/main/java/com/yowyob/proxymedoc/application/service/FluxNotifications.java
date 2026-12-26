package com.yowyob.proxymedoc.application.service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.domain.model.SignalNotification;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

/**
 * NOT-03 : canal temps réel par compte connecté (plusieurs onglets partagent le même canal). En
 * mémoire : une seule instance du backend en v1. Un signal émis quand personne n'écoute est perdu,
 * ce qui est prévu : à la reconnexion, le client relit sa boîte de réception.
 */
@Component
public class FluxNotifications {

    private final Map<Long, Sinks.Many<SignalNotification>> canaux = new ConcurrentHashMap<>();

    public Flux<SignalNotification> abonner(Long utilisateurId) {
        return Flux.defer(() -> canaux
                .computeIfAbsent(utilisateurId, id -> Sinks.many().multicast().directBestEffort())
                .asFlux()
                // Dernier abonné parti : le canal est libéré.
                .doFinally(signal -> canaux.computeIfPresent(utilisateurId,
                        (id, canal) -> canal.currentSubscriberCount() == 0 ? null : canal)));
    }

    public void pousser(Long utilisateurId, SignalNotification signal) {
        Sinks.Many<SignalNotification> canal = canaux.get(utilisateurId);
        if (canal != null) {
            // Émissions concurrentes (plusieurs événements distribués) : sérialisées par canal.
            synchronized (canal) {
                canal.tryEmitNext(signal);
            }
        }
    }

    /** Nombre de comptes ayant un canal ouvert (supervision, tests). */
    int canauxOuverts() {
        return canaux.size();
    }
}
