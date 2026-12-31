package com.yowyob.proxymedoc.adapter.in.planification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.service.ExpirationRetraitService;

/** Vérifie chaque minute les réservations prêtes non retirées. */
@Component
public class ExpirationRetraits {

    private static final Logger LOGGER = LoggerFactory.getLogger(ExpirationRetraits.class);

    private final ExpirationRetraitService expiration;

    public ExpirationRetraits(ExpirationRetraitService expiration) {
        this.expiration = expiration;
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void executer() {
        expiration.expirer().subscribe(
                n -> { },
                e -> LOGGER.warn("Expiration des retraits reportée : {}", e.getMessage()));
    }
}
