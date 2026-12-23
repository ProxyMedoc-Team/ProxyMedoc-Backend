package com.yowyob.proxymedoc.application.port.in;

import java.util.List;
import com.yowyob.proxymedoc.domain.model.MessageReservation;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/** MSG-01 : conversation d'une réservation, réservée au patient et à l'officine concernés (sinon 404). */
public interface MessagesReservationUseCase {

    /** Les messages, et si l'acteur peut encore écrire. */
    record Conversation(List<MessageReservation> messages, boolean ouverte) {
    }

    Mono<Conversation> lire(Utilisateur acteur, Long reservationId);

    /** 409 si la conversation est fermée. */
    Mono<MessageReservation> ecrire(Utilisateur acteur, Long reservationId, String texte);
}
