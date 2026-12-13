package com.yowyob.proxymedoc.adapter.in.planification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.in.ReservationsUseCase;

/** Chaque nuit à 1 h (et au démarrage) : passe en EXPIREE les réservations dont la date est dépassée. */
@Component
public class ExpirationReservations {

    private static final Logger LOGGER = LoggerFactory.getLogger(ExpirationReservations.class);

    private final ReservationsUseCase reservations;

    public ExpirationReservations(ReservationsUseCase reservations) {
        this.reservations = reservations;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void auDemarrage() {
        executer();
    }

    @Scheduled(cron = "${app.reservations.expiration-cron:0 0 1 * * *}")
    public void executer() {
        // defer : une erreur levée avant même l'abonnement est journalisée comme les autres.
        reactor.core.publisher.Mono.defer(reservations::expirerEchues).subscribe(
                n -> {
                    if (n > 0) LOGGER.info("{} réservation(s) expirée(s)", n);
                },
                e -> LOGGER.error("Expiration des réservations en échec", e));
    }
}
