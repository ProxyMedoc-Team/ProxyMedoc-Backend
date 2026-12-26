package com.yowyob.proxymedoc.application.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.yowyob.proxymedoc.application.port.in.MessagesReservationUseCase;
import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import com.yowyob.proxymedoc.application.port.out.MessageReservationRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.ReservationRepositoryPort;
import com.yowyob.proxymedoc.domain.model.MessageReservation;
import com.yowyob.proxymedoc.domain.model.MessageReservation.Cote;
import com.yowyob.proxymedoc.domain.model.Reservation;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.MessageRecu;
import reactor.core.publisher.Mono;

/**
 * MSG-01. Seuls les participants y accèdent : le patient de la réservation et le personnel de son
 * officine (contrôle par objet, IDN-07). L'administrateur n'y a pas accès. Chaque message prévient
 * l'autre partie par une notification neutre, sans le texte.
 */
@Service
public class MessageReservationService implements MessagesReservationUseCase {

    private static final String ACTION = "lire ou écrire les messages d'une réservation";

    private final ReservationRepositoryPort reservations;
    private final MessageReservationRepositoryPort messages;
    private final EvenementsPort evenements;

    public MessageReservationService(ReservationRepositoryPort reservations, MessageReservationRepositoryPort messages,
                                     EvenementsPort evenements) {
        this.reservations = reservations;
        this.messages = messages;
        this.evenements = evenements;
    }

    @Override
    public Mono<Conversation> lire(Utilisateur acteur, Long reservationId) {
        return participant(acteur, reservationId)
                .flatMap(r -> messages.deLaReservation(r.getId()).collectList()
                        .map(liste -> new Conversation(liste, MessageReservation.estOuverte(r, LocalDate.now()))));
    }

    @Override
    @Transactional
    public Mono<MessageReservation> ecrire(Utilisateur acteur, Long reservationId, String texte) {
        return participant(acteur, reservationId)
                .flatMap(r -> {
                    Cote cote = r.estDuPatient(acteur) ? Cote.PATIENT : Cote.OFFICINE;
                    MessageReservation m = MessageReservation.ecrire(r, acteur, cote, texte, LocalDateTime.now());
                    return messages.save(m)
                            .flatMap(saved -> evenements.publier(new MessageRecu(r.getId(), r.getPatientId(),
                                            r.getPharmacieId(), cote == Cote.PATIENT))
                                    .thenReturn(saved));
                });
    }

    private Mono<Reservation> participant(Utilisateur acteur, Long reservationId) {
        return ControleAcces.exigerAcces(reservations.findById(reservationId), acteur,
                (u, r) -> r.estDuPatient(u) || r.estDeLaPharmacieDe(u), ACTION, "Réservation");
    }
}
