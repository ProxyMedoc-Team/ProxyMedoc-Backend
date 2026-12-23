package com.yowyob.proxymedoc.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.domain.model.SignalNotification;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import reactor.test.StepVerifier;

/** NOT-03 : canal temps réel par compte. */
class FluxNotificationsTest {

    private final FluxNotifications flux = new FluxNotifications();
    private final SignalNotification signal = new SignalNotification(TypeNotification.RESERVATION, LocalDateTime.now());

    @Test
    void seulLeCompteConcerneRecoitLeSignal() {
        StepVerifier.create(flux.abonner(1L).take(1))
                .then(() -> {
                    flux.pousser(2L, new SignalNotification(TypeNotification.COMPTE, LocalDateTime.now()));
                    flux.pousser(1L, signal);
                })
                .expectNext(signal)
                .expectComplete()
                .verify(Duration.ofSeconds(5));
    }

    @Test
    void plusieursOngletsRecoiventLeMemeSignal() {
        var a = flux.abonner(1L).take(1);
        var b = flux.abonner(1L).take(1);
        StepVerifier.create(a.mergeWith(b))
                .then(() -> flux.pousser(1L, signal))
                .expectNext(signal, signal)
                .expectComplete()
                .verify(Duration.ofSeconds(5));
    }

    @Test
    void leCanalEstLibereQuandPlusPersonneNEcoute() {
        StepVerifier.create(flux.abonner(1L).take(1))
                .then(() -> flux.pousser(1L, signal))
                .expectNext(signal)
                .verifyComplete();
        assertThat(flux.canauxOuverts()).isZero();
        // Sans abonné, un signal est simplement perdu (le client relira sa boîte).
        flux.pousser(1L, signal);
        assertThat(flux.canauxOuverts()).isZero();
    }
}
