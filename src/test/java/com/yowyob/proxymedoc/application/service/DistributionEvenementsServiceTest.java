package com.yowyob.proxymedoc.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.application.port.in.AbonneEvenements;
import com.yowyob.proxymedoc.application.port.out.EvenementsSortantsPort;
import com.yowyob.proxymedoc.domain.model.evenement.EvenementSortant;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.StockRevenu;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** NOT-01 : distribution de l'outbox, nouveaux essais et abandon. */
class DistributionEvenementsServiceTest {

    private EvenementsSortantsPort outbox;
    private AbonneEvenements premier;
    private AbonneEvenements second;
    private DistributionEvenementsService service;

    @BeforeEach
    void setUp() {
        outbox = mock(EvenementsSortantsPort.class);
        premier = mock(AbonneEvenements.class);
        second = mock(AbonneEvenements.class);
        service = new DistributionEvenementsService(outbox, List.of(premier, second));
        when(outbox.marquerTraite(any())).thenReturn(Mono.empty());
        when(outbox.reporter(any(), any(), anyString())).thenReturn(Mono.empty());
        when(outbox.abandonner(any(), anyString())).thenReturn(Mono.empty());
        when(premier.recevoir(any())).thenReturn(Mono.empty());
        when(second.recevoir(any())).thenReturn(Mono.empty());
    }

    private void lot(EvenementSortant... evenements) {
        when(outbox.reserver(anyInt(), any())).thenReturn(Flux.just(evenements));
    }

    private static EvenementSortant evenement(long id, int tentatives) {
        return new EvenementSortant(id, "StockRevenu", new StockRevenu(10L, 3L, 5L), tentatives);
    }

    @Test
    void chaqueAbonneRecoitLEvenementPuisIlEstMarqueTraite() {
        lot(evenement(1, 0));
        assertThat(service.distribuerLot().block()).isEqualTo(1L);
        verify(premier).recevoir(evenement(1, 0));
        verify(second).recevoir(evenement(1, 0));
        verify(outbox).marquerTraite(1L);
    }

    @Test
    void unEchecReporteLEvenementSansBloquerLesSuivants() {
        lot(evenement(1, 2), evenement(2, 0));
        when(premier.recevoir(evenement(1, 2))).thenReturn(Mono.error(new IllegalStateException("Kernel injoignable")));

        LocalDateTime avant = LocalDateTime.now();
        assertThat(service.distribuerLot().block()).isEqualTo(1L);

        verify(outbox, never()).marquerTraite(1L);
        verify(outbox).reporter(eq(1L), org.mockito.ArgumentMatchers.argThat(d -> !d.isBefore(avant.plusSeconds(19))),
                org.mockito.ArgumentMatchers.contains("Kernel injoignable"));
        verify(second, never()).recevoir(evenement(1, 2));
        verify(outbox).marquerTraite(2L);
    }

    @Test
    void apresLeDernierEssaiLEvenementEstAbandonne() {
        lot(evenement(1, DistributionEvenementsService.MAX_TENTATIVES - 1));
        when(premier.recevoir(any())).thenReturn(Mono.error(new IllegalStateException("panne")));
        service.distribuerLot().block();
        verify(outbox).abandonner(eq(1L), org.mockito.ArgumentMatchers.contains("panne"));
        verify(outbox, never()).reporter(any(), any(), anyString());
    }

    @Test
    void unEvenementIllisibleEstAbandonneSansAppelerLesAbonnes() {
        lot(new EvenementSortant(1L, "Inconnu", null, 0));
        service.distribuerLot().block();
        verify(outbox).abandonner(eq(1L), anyString());
        verify(premier, never()).recevoir(any());
    }

    @Test
    void leDelaiDoubleAChaqueEssaiEtPlafonneAUneHeure() {
        assertThat(DistributionEvenementsService.delai(1)).isEqualTo(Duration.ofSeconds(5));
        assertThat(DistributionEvenementsService.delai(2)).isEqualTo(Duration.ofSeconds(10));
        assertThat(DistributionEvenementsService.delai(3)).isEqualTo(Duration.ofSeconds(20));
        assertThat(DistributionEvenementsService.delai(30)).isEqualTo(Duration.ofHours(1));
    }
}
