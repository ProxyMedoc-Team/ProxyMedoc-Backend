package com.yowyob.proxymedoc.application.service;

import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.out.MembreOfficineRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.NotificationRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Notification;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Envoi des notifications de la cloche. Les services métier l'appellent à chaque événement
 * important (réservation, ordonnance, validation de pharmacie...).
 */
@Component
public class Notificateur {

    private final NotificationRepositoryPort notifications;
    private final UtilisateurRepositoryPort utilisateurs;
    private final MembreOfficineRepositoryPort membres;

    public Notificateur(NotificationRepositoryPort notifications, UtilisateurRepositoryPort utilisateurs,
                        MembreOfficineRepositoryPort membres) {
        this.notifications = notifications;
        this.utilisateurs = utilisateurs;
        this.membres = membres;
    }

    public Mono<Void> notifier(Long destinataireId, TypeNotification type, String message) {
        if (destinataireId == null) {
            return Mono.empty();
        }
        return notifications.save(Notification.pour(destinataireId, type, message)).then();
    }

    /** Le titulaire qui a ouvert la pharmacie et son personnel actif (IDN-06), une fois chacun. */
    public Mono<Void> notifierPharmacie(Long pharmacieId, TypeNotification type, String message) {
        if (pharmacieId == null) {
            return Mono.empty();
        }
        Flux<Long> titulaires = utilisateurs.findByPharmacieId(pharmacieId)
                .filter(u -> u.getRole() == Role.PHARMACIE)
                .map(u -> u.getId());
        return Flux.concat(titulaires, membres.utilisateursActifs(pharmacieId))
                .distinct()
                .concatMap(id -> notifier(id, type, message))
                .then();
    }

    /** Tous les administrateurs (nouvelle pharmacie à valider...). */
    public Mono<Void> notifierAdmins(TypeNotification type, String message) {
        return utilisateurs.findByRole(Role.ADMIN)
                .concatMap(admin -> notifier(admin.getId(), type, message))
                .then();
    }
}
