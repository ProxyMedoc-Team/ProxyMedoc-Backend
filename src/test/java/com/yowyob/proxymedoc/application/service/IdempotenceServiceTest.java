package com.yowyob.proxymedoc.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.application.port.in.IdempotenceUseCase.Reservation;
import com.yowyob.proxymedoc.application.port.out.IdempotencePort;
import com.yowyob.proxymedoc.application.port.out.IdempotencePort.ReponseMemorisee;
import reactor.core.publisher.Mono;

class IdempotenceServiceTest {

    private final Instant maintenant = Instant.parse("2026-12-30T12:00:00Z");
    private IdempotencePort memoire;
    private IdempotenceService service;

    @BeforeEach
    void setUp() {
        memoire = mock(IdempotencePort.class);
        when(memoire.oublier(anyLong(), anyString())).thenReturn(Mono.empty());
        when(memoire.terminer(anyLong(), anyString(), anyInt(), any(), any())).thenReturn(Mono.empty());
        service = new IdempotenceService(memoire, Clock.fixed(maintenant, ZoneOffset.UTC));
    }

    @Test
    void uneCleNeuveSExecute() {
        when(memoire.reserver(1L, "k", "POST", "/api/x")).thenReturn(Mono.just(true));
        assertThat(service.reserver(1L, "k", "POST", "/api/x").block()).isInstanceOf(Reservation.Nouvelle.class);
    }

    @Test
    void uneCleConnueEstRejoueeEnCoursOuEnConflit() {
        when(memoire.reserver(1L, "k", "POST", "/api/x")).thenReturn(Mono.just(false));
        ReponseMemorisee terminee = new ReponseMemorisee("POST", "/api/x", false, 201, "application/json", new byte[]{1});
        when(memoire.lire(1L, "k")).thenReturn(Mono.just(terminee));
        assertThat(service.reserver(1L, "k", "POST", "/api/x").block()).isEqualTo(new Reservation.Rejeu(terminee));

        when(memoire.lire(1L, "k")).thenReturn(Mono.just(new ReponseMemorisee("POST", "/api/x", true, null, null, null)));
        assertThat(service.reserver(1L, "k", "POST", "/api/x").block()).isInstanceOf(Reservation.EnCours.class);

        when(memoire.lire(1L, "k")).thenReturn(Mono.just(terminee));
        when(memoire.reserver(1L, "k", "POST", "/api/y")).thenReturn(Mono.just(false));
        assertThat(service.reserver(1L, "k", "POST", "/api/y").block()).isInstanceOf(Reservation.Conflit.class);
    }

    @Test
    void uneErreurServeurOuUneReponseTropGrosseLibereLaCle() {
        service.terminer(1L, "k", 503, "application/json", new byte[0]).block();
        service.terminer(1L, "k2", 200, "application/json", new byte[IdempotenceService.CORPS_MAX + 1]).block();
        verify(memoire).oublier(1L, "k");
        verify(memoire).oublier(1L, "k2");
        verify(memoire, never()).terminer(anyLong(), anyString(), anyInt(), any(), any());
    }

    @Test
    void uneReponseNormaleEstMemoriseeMemeSansCorps() {
        service.terminer(1L, "k", 204, null, null).block();
        verify(memoire).terminer(eq(1L), eq("k"), eq(204), eq(null), any());
    }

    @Test
    void laPurgeGardeVingtQuatreHeuresEtLibereLesReservationsAbandonnees() {
        when(memoire.purger(any(), any())).thenReturn(Mono.just(3L));
        assertThat(service.purger().block()).isEqualTo(3L);
        verify(memoire).purger(maintenant.minus(IdempotenceService.CONSERVATION), maintenant.minus(IdempotenceService.ABANDON));
    }

    @Test
    void leFormatDeLaCleEstControle() {
        assertThat(IdempotenceService.cleValide("6f1c2a5e-commande:1")).isTrue();
        assertThat(IdempotenceService.cleValide("")).isFalse();
        assertThat(IdempotenceService.cleValide("a b")).isFalse();
        assertThat(IdempotenceService.cleValide("x".repeat(101))).isFalse();
    }
}
