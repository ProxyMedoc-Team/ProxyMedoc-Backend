package com.yowyob.proxymedoc.application.port.out;

import com.yowyob.proxymedoc.domain.model.TypeNotification;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/** Dépôt d'une notification dans la boîte d'un compte (Kernel NOTIFICATION, ou table locale en développement). */
public interface EnvoiNotificationPort {

    /**
     * Dépose la notification. Idempotent : un second appel avec la même {@code cle} ne crée pas de
     * doublon (rejeu de l'outbox après une panne).
     */
    Mono<Void> envoyer(Utilisateur destinataire, TypeNotification type, String message, String cle);
}
