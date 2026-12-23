package com.yowyob.proxymedoc.adapter.in.planification;

import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.in.DistributionEvenementsUseCase;
import reactor.core.publisher.Mono;

/**
 * NOT-01 : toutes les 2 s, distribue les événements de l'outbox. Un seul lot à la fois sur cette
 * instance ; plusieurs instances peuvent tourner en parallèle (réservation SKIP LOCKED).
 * Désactivable (tests) : {@code app.evenements.distribution.enabled=false}.
 */
@Component
@ConditionalOnProperty(name = "app.evenements.distribution.enabled", havingValue = "true", matchIfMissing = true)
public class DistributionEvenements {

    private static final Logger LOGGER = LoggerFactory.getLogger(DistributionEvenements.class);

    private final DistributionEvenementsUseCase distribution;
    private final AtomicBoolean enCours = new AtomicBoolean(false);

    public DistributionEvenements(DistributionEvenementsUseCase distribution) {
        this.distribution = distribution;
    }

    @Scheduled(fixedDelayString = "${app.evenements.distribution.delai-ms:2000}",
            initialDelayString = "${app.evenements.distribution.delai-ms:2000}")
    public void executer() {
        if (!enCours.compareAndSet(false, true)) {
            return;
        }
        Mono.defer(distribution::distribuerLot)
                .doFinally(signal -> enCours.set(false))
                .subscribe(
                        n -> {
                            if (n > 0) LOGGER.debug("{} événement(s) distribué(s)", n);
                        },
                        e -> LOGGER.error("Distribution des événements en échec", e));
    }
}
