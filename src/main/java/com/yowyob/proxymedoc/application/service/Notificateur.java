package com.yowyob.proxymedoc.application.service;

import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.out.NotificationRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Notification;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import reactor.core.publisher.Mono;

/**
 * Envoi des notifications de la cloche. Les services métier l'appellent à chaque événement
 * important (réservation, ordonnance, validation de pharmacie...).
 */
@Component
public class Notificateur {

    private final NotificationRepositoryPort notifications;
    private final UtilisateurRepositoryPort utilisateurs;

    public Notificateur(NotificationRepositoryPort notifications, UtilisateurRepositoryPort utilisateurs) {
        this.notifications = notifications;
        this.utilisateurs = utilisateurs;
    }

    public Mono<Void> notifier(Long destinataireId, TypeNotification type, String message) {
        if (destinataireId == null) {
            return Mono.empty();
        }
        return notifications.save(Notification.pour(destinataireId, type, message)).then();
    }

    /** Tous les pharmaciens qui gèrent la pharmacie. */
    public Mono<Void> notifierPharmacie(Long pharmacieId, TypeNotification type, String message) {
        if (pharmacieId == null) {
            return Mono.empty();
        }
        return utilisateurs.findByPharmacieId(pharmacieId)
                .filter(u -> u.getRole() == Role.PHARMACIE)
                .concatMap(u -> notifier(u.getId(), type, message))
                .then();
    }

    /** Tous les administrateurs (nouvelle pharmacie à valider...). */
    public Mono<Void> notifierAdmins(TypeNotification type, String message) {
        return utilisateurs.findByRole(Role.ADMIN)
                .concatMap(admin -> notifier(admin.getId(), type, message))
                .then();
    }
}
