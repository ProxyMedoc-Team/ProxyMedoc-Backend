package com.yowyob.proxymedoc.adapter.in.web;

import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.NotificationsUseCase;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import reactor.core.publisher.Mono;

/** Notifications de l'utilisateur connecté (cloche). */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationsUseCase notifications;
    private final UtilisateurCourant courant;

    public NotificationController(NotificationsUseCase notifications, UtilisateurCourant courant) {
        this.notifications = notifications;
        this.courant = courant;
    }

    /** Les plus récentes d'abord. */
    @GetMapping("/me")
    public Mono<List<Map<String, Object>>> mesNotifications() {
        return courant.requis().flatMap(u -> notifications.mesNotifications(u).map(Payloads::notification).collectList());
    }

    /** Nombre de non lues (badge de la cloche). */
    @GetMapping("/me/non-lues")
    public Mono<Map<String, Object>> nonLues() {
        return courant.requis().flatMap(notifications::nombreNonLues).map(n -> Map.<String, Object>of("count", n));
    }

    @PatchMapping("/{id}/lue")
    public Mono<Map<String, Object>> marquerLue(@PathVariable Long id) {
        return courant.requis()
                .flatMap(u -> notifications.marquerLue(id, u))
                .flatMap(ok -> ok ? Mono.just(Map.<String, Object>of("success", true))
                        : Mono.error(new IntrouvableException("Notification introuvable")));
    }

    @PatchMapping("/me/lues")
    public Mono<Map<String, Object>> marquerToutesLues() {
        return courant.requis().flatMap(notifications::marquerToutesLues)
                .map(n -> Map.<String, Object>of("success", true, "count", n));
    }
}
