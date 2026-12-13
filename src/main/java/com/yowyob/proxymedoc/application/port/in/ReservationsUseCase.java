package com.yowyob.proxymedoc.application.port.in;

import java.time.LocalDate;
import com.yowyob.proxymedoc.domain.model.Reservation;
import com.yowyob.proxymedoc.domain.model.StatutReservation;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface ReservationsUseCase {

    record ReservationDetaillee(Reservation reservation, String medicamentNom, String pharmacieNom, String patientNom) {
    }

    Mono<ReservationDetaillee> creer(Utilisateur patient, Long medicamentId, Long pharmacieId, Integer quantite,
                                     LocalDate dateExpiration);

    /** Patient : les siennes. Pharmacien : celles de sa pharmacie. Admin : toutes. */
    Flux<ReservationDetaillee> lister(Utilisateur user);

    Mono<ReservationDetaillee> changerStatut(Long id, Utilisateur user, StatutReservation statut, String motif);

    /** Passe en EXPIREE les réservations actives dont la date est dépassée ; renvoie leur nombre. */
    Mono<Long> expirerEchues();
}
