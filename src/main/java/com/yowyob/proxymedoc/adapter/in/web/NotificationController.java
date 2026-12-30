package com.yowyob.proxymedoc.adapter.in.web;

import static com.yowyob.proxymedoc.adapter.in.web.Listes.TRI_DATE;
import com.yowyob.proxymedoc.domain.model.Tri;
import java.time.Duration;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.NotificationsUseCase;
import com.yowyob.proxymedoc.application.port.out.BoiteReceptionPort.Lecteur;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.model.Pagination;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Notifications de l'utilisateur connecté : boîte de réception (NOT-02) et temps réel (NOT-03). */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    /** Commentaire SSE régulier : les proxys ne coupent pas une connexion silencieuse. */
    static final Duration BATTEMENT = Duration.ofSeconds(25);

    private final NotificationsUseCase notifications;
    private final UtilisateurCourant courant;

    public NotificationController(NotificationsUseCase notifications, UtilisateurCourant courant) {
        this.notifications = notifications;
        this.courant = courant;
    }

    /** Page de notifications, les plus récentes d'abord : { contenu[], page, taille, total, pages }. */
    @GetMapping("/me")
    public Mono<Map<String, Object>> mesNotifications(@RequestParam(required = false) Boolean nonLues,
                                                      @RequestParam(required = false) Integer page,
                                                      @RequestParam(required = false) Integer taille,
                                                      @RequestParam(required = false) String tri) {
        return lecteur().flatMap(l -> notifications.mesNotifications(l, Boolean.TRUE.equals(nonLues),
                        Pagination.de(page, taille, Tri.lire(tri, TRI_DATE, null))))
                .map(p -> Payloads.page(p, Payloads::notification));
    }

    /** Nombre de non lues (badge de la cloche). */
    @GetMapping("/me/non-lues")
    public Mono<Map<String, Object>> nonLues() {
        return lecteur().flatMap(notifications::nombreNonLues).map(n -> Map.<String, Object>of("count", n));
    }

    /** Idempotent : 200 aussi si elle était déjà lue ; 404 si elle n'existe pas ou n'est pas à vous. */
    @PatchMapping("/{id}/lue")
    public Mono<Map<String, Object>> marquerLue(@PathVariable String id) {
        return lecteur()
                .flatMap(l -> notifications.marquerLue(l, id))
                .flatMap(ok -> ok ? Mono.just(Map.<String, Object>of("success", true))
                        : Mono.error(new IntrouvableException("Notification introuvable")));
    }

    @PatchMapping("/me/lues")
    public Mono<Map<String, Object>> marquerToutesLues() {
        return lecteur().flatMap(notifications::marquerToutesLues)
                .map(n -> Map.<String, Object>of("success", true, "count", n));
    }

    /**
     * NOT-03 : flux SSE. Chaque événement « notification » porte { type, date } sans le message :
     * le client relit /me. À la reconnexion, relire /me (un signal peut avoir été perdu). Le jeton
     * passe dans l'en-tête Authorization : utiliser un client SSE fondé sur fetch (EventSource ne
     * permet pas d'en-tête).
     */
    @GetMapping(value = "/flux", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<Map<String, Object>>> flux() {
        return lecteur().flatMapMany(l -> {
            Flux<ServerSentEvent<Map<String, Object>>> signaux = notifications.flux(l)
                    .map(s -> ServerSentEvent.<Map<String, Object>>builder()
                            .event("notification")
                            .data(Payloads.signal(s))
                            .build());
            Flux<ServerSentEvent<Map<String, Object>>> battements = Flux.interval(BATTEMENT)
                    .map(i -> ServerSentEvent.<Map<String, Object>>builder().comment("ping").build());
            ServerSentEvent<Map<String, Object>> ouverture = ServerSentEvent.<Map<String, Object>>builder()
                    .event("ouvert").data(Map.of()).build();
            return Flux.concat(Mono.just(ouverture), Flux.merge(signaux, battements));
        });
    }

    private Mono<Lecteur> lecteur() {
        return courant.requis().zipWith(courant.session(), (u, s) -> new Lecteur(u, s.jeton()));
    }
}
