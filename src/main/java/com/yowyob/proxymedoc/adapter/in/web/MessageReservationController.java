package com.yowyob.proxymedoc.adapter.in.web;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.MessagesReservationUseCase;
import reactor.core.publisher.Mono;

/** MSG-01 : messages patient–officine d'une réservation (participants seulement, sinon 404). */
@RestController
@RequestMapping("/api/reservations/{id}/messages")
public class MessageReservationController {

    public record MessageRequest(String texte) {
    }

    private final MessagesReservationUseCase messages;
    private final UtilisateurCourant courant;

    public MessageReservationController(MessagesReservationUseCase messages, UtilisateurCourant courant) {
        this.messages = messages;
        this.courant = courant;
    }

    /** { messages[], ouverte } : messages dans l'ordre d'écriture. */
    @GetMapping
    public Mono<Map<String, Object>> lire(@PathVariable Long id) {
        return courant.requis().flatMap(u -> messages.lire(u, id)).map(Payloads::conversation);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<Map<String, Object>> ecrire(@PathVariable Long id, @RequestBody(required = false) MessageRequest r) {
        return courant.requis()
                .flatMap(u -> messages.ecrire(u, id, r == null ? null : r.texte()))
                .map(Payloads::message);
    }
}
