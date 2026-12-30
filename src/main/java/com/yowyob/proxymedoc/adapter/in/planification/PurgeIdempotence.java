package com.yowyob.proxymedoc.adapter.in.planification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.in.IdempotenceUseCase;
import reactor.core.publisher.Mono;

/** AUD-04 : toutes les heures, oublie les réponses de plus de 24 h et les réservations abandonnées. */
@Component
public class PurgeIdempotence {

    private static final Logger LOGGER = LoggerFactory.getLogger(PurgeIdempotence.class);

    private final IdempotenceUseCase idempotence;

    public PurgeIdempotence(IdempotenceUseCase idempotence) {
        this.idempotence = idempotence;
    }

    @Scheduled(cron = "${app.idempotence.purge-cron:0 5 * * * *}")
    public void executer() {
        Mono.defer(idempotence::purger).subscribe(
                n -> {
                    if (n > 0) LOGGER.info("{} clé(s) Idempotency-Key purgée(s)", n);
                },
                e -> LOGGER.error("Purge des clés d'idempotence en échec", e));
    }
}
