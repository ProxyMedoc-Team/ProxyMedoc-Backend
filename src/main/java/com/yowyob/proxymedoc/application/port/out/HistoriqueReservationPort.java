package com.yowyob.proxymedoc.application.port.out;

import java.time.LocalDateTime;
import com.yowyob.proxymedoc.domain.model.StatutReservation;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface HistoriqueReservationPort {

    record Etape(Long reservationId, StatutReservation ancien, StatutReservation nouveau,
                 Long auteurId, String motif, LocalDateTime creeLe) {
    }

    /** La date est fixée par la base. */
    Mono<Void> ajouter(Etape etape);

    Flux<Etape> parReservation(Long reservationId);
}
