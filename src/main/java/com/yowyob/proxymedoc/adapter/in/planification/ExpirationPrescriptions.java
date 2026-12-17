package com.yowyob.proxymedoc.adapter.in.planification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsUseCase;
import reactor.core.publisher.Mono;

/**
 * ORD-06 et PAR-03 : chaque nuit (et au démarrage), passe en EXPIREE les ordonnances émises dont
 * la date est dépassée ; leur partage prend fin et le bloc Réservation est prévenu par événement.
 */
@Component
public class ExpirationPrescriptions {

    private static final Logger LOGGER = LoggerFactory.getLogger(ExpirationPrescriptions.class);

    private final PrescriptionsUseCase prescriptions;

    public ExpirationPrescriptions(PrescriptionsUseCase prescriptions) {
        this.prescriptions = prescriptions;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void auDemarrage() {
        executer();
    }

    @Scheduled(cron = "${app.prescriptions.expiration-cron:0 15 1 * * *}")
    public void executer() {
        Mono.defer(prescriptions::expirerEchues).subscribe(
                n -> {
                    if (n > 0) LOGGER.info("{} ordonnance(s) expirée(s)", n);
                },
                e -> LOGGER.error("Expiration des ordonnances en échec", e));
    }
}
