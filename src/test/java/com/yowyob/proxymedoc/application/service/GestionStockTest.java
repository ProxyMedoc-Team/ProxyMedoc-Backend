package com.yowyob.proxymedoc.application.service;

import static com.yowyob.proxymedoc.domain.model.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.application.port.out.MouvementStockRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort.EtatMouvement;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.MouvementStock.Demande;
import com.yowyob.proxymedoc.domain.model.Stock;
import com.yowyob.proxymedoc.domain.model.TypeMouvement;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class GestionStockTest {

    private StockRepositoryPort stocks;
    private MouvementStockRepositoryPort mouvements;
    private Notificateur notificateur;
    private GestionStock gestion;
    private final Medicament amox = medicament(5, 10L, "Amoxicilline", "500 mg");

    @BeforeEach
    void setUp() {
        stocks = mock(StockRepositoryPort.class);
        mouvements = mock(MouvementStockRepositoryPort.class);
        notificateur = mock(Notificateur.class);
        gestion = new GestionStock(stocks, mouvements, notificateur);
        when(mouvements.save(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(notificateur.notifierPharmacie(anyLong(), any(), any())).thenReturn(Mono.empty());
    }

    private Stock apres(int physique, int bloque, int seuil) {
        Stock s = stock(1, 5L, 10L, physique, 500);
        s.setQuantiteBloquee(bloque);
        s.setSeuilAlerte(seuil);
        when(stocks.findById(1L)).thenReturn(Mono.just(s));
        return s;
    }

    @Test
    void passerAuSeuilPrevientLOfficineUneFois() {
        apres(5, 0, 5);
        when(stocks.appliquerMouvement(1L, -3, null)).thenReturn(Mono.just(new EtatMouvement(8, 5, 0, 5)));
        var r = gestion.appliquer(stock(1, 5L, 10L, 8, 500), amox, Demande.de(TypeMouvement.SORTIE, 3, "Vente"), 2L).block();
        assertThat(r.alerte()).isEqualTo(GestionStock.ALERTE_FAIBLE);
        assertThat(r.mouvement().getQuantite()).isEqualTo(-3);
        verify(notificateur).notifierPharmacie(eq(10L), eq(TypeNotification.RUPTURE_STOCK), contains("Stock bas : Amoxicilline"));
    }

    @Test
    void dejaAuSeuilOnNePrevientPasDeNouveau() {
        apres(3, 0, 5);
        when(stocks.appliquerMouvement(1L, -1, null)).thenReturn(Mono.just(new EtatMouvement(4, 3, 0, 5)));
        var r = gestion.appliquer(stock(1, 5L, 10L, 4, 500), amox, Demande.de(TypeMouvement.SORTIE, 1, "Vente"), 2L).block();
        assertThat(r.alerte()).isNull();
        verify(notificateur, never()).notifierPharmacie(anyLong(), any(), any());
    }

    @Test
    void laRuptureTientCompteDuStockBloque() {
        apres(3, 3, 0);
        when(stocks.appliquerMouvement(1L, null, 3)).thenReturn(Mono.just(new EtatMouvement(6, 3, 3, 0)));
        var r = gestion.appliquer(stock(1, 5L, 10L, 6, 500), amox, Demande.de(TypeMouvement.INVENTAIRE, 3, "Comptage"), 2L).block();
        assertThat(r.alerte()).isEqualTo(GestionStock.ALERTE_RUPTURE);
        verify(notificateur).notifierPharmacie(eq(10L), eq(TypeNotification.RUPTURE_STOCK), contains("Rupture"));
    }

    @Test
    void uneOffreDesactiveeNAlertePas() {
        apres(0, 0, 0).desactiver();
        when(stocks.appliquerMouvement(1L, -2, null)).thenReturn(Mono.just(new EtatMouvement(2, 0, 0, 0)));
        var r = gestion.appliquer(stock(1, 5L, 10L, 2, 500), amox, Demande.de(TypeMouvement.SORTIE, 2, "Péremption"), 2L).block();
        assertThat(r.alerte()).isNull();
    }

    @Test
    void descendreSousLeStockReserveEstRefuseSansHistoriser() {
        Stock s = stock(1, 5L, 10L, 5, 500);
        s.setQuantiteBloquee(4);
        when(stocks.appliquerMouvement(1L, -2, null)).thenReturn(Mono.empty());
        StepVerifier.create(gestion.appliquer(s, amox, Demande.de(TypeMouvement.SORTIE, 2, "Casse"), 2L))
                .expectErrorMatches(e -> e instanceof TransitionInterditeException && e.getMessage().contains("réservé (4)"))
                .verify();
        verify(mouvements, never()).save(any());
    }
}
