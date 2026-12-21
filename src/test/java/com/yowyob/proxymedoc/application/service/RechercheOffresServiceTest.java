package com.yowyob.proxymedoc.application.service;

import static com.yowyob.proxymedoc.domain.model.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.application.port.in.RechercheOffresUseCase.Criteres;
import com.yowyob.proxymedoc.application.port.out.CartographiePort;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.RechercheRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class RechercheOffresServiceTest {

    private RechercheRepositoryPort recherches;
    private RechercheOffresService service;

    private static Pharmacie officine(long id, double lat, double lon, String quartier) {
        Pharmacie p = pharmacie(id, StatutPharmacie.VALIDEE);
        p.setLatitude(lat);
        p.setLongitude(lon);
        p.setQuartier(quartier);
        return p;
    }

    @BeforeEach
    void setUp() {
        PharmacieRepositoryPort pharmacies = mock(PharmacieRepositoryPort.class);
        StockRepositoryPort stocks = mock(StockRepositoryPort.class);
        MedicamentRepositoryPort medicaments = mock(MedicamentRepositoryPort.class);
        CartographiePort cartographie = mock(CartographiePort.class);
        recherches = mock(RechercheRepositoryPort.class);
        service = new RechercheOffresService(pharmacies, stocks, medicaments, recherches, cartographie);
        // Bastos (proche, cher) ; Mvog-Ada (plus loin, moins cher) ; Biyem-Assi (loin, le moins cher).
        when(pharmacies.findByStatut(StatutPharmacie.VALIDEE)).thenReturn(Flux.just(
                officine(1, 3.8930, 11.5130, "Bastos"), officine(2, 3.8610, 11.5300, "Mvog-Ada"),
                officine(3, 3.8350, 11.4880, "Biyem-Assi")));
        when(stocks.findReservables()).thenReturn(Flux.just(stock(1, 10L, 1L, 5, 900), stock(2, 20L, 2L, 5, 600),
                stock(3, 30L, 3L, 5, 400)));
        when(medicaments.findAllById(any())).thenReturn(Flux.just(medicament(10, 1L, "Paracétamol", "500 mg"),
                medicament(20, 2L, "Paracétamol", "500 mg"), medicament(30, 3L, "Paracétamol", "500 mg")));
        when(cartographie.distancesRoutieres(anyDouble(), anyDouble(), any())).thenReturn(Mono.just(Map.of()));
        when(recherches.save(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
    }

    private static Criteres criteres(String tri, Double rayon, String quartier) {
        return new Criteres("paracetamol", 3.8940, 11.5120, tri, rayon, quartier);
    }

    @Test
    void lesTrisChangentLOrdre() {
        assertThat(service.rechercher(criteres("distance", null, null), Pagination.de(0, 20), null).block().contenu())
                .extracting(e -> e.offre().pharmacie().getId()).containsExactly(1L, 2L, 3L);
        assertThat(service.rechercher(criteres("prix", null, null), Pagination.de(0, 20), null).block().contenu())
                .extracting(e -> e.offre().pharmacie().getId()).containsExactly(3L, 2L, 1L);
    }

    @Test
    void leRayonEtLeQuartierFiltrent() {
        assertThat(service.rechercher(criteres("distance", 5.0, null), Pagination.de(0, 20), null).block().total())
                .isEqualTo(2);
        assertThat(service.rechercher(criteres(null, null, "mvog ada"), Pagination.de(0, 20), null).block().contenu())
                .extracting(e -> e.offre().pharmacie().getId()).containsExactly(2L);
    }

    @Test
    void laPaginationNeCompteLaRechercheQuUneFois() {
        var p0 = service.rechercher(criteres("prix", null, null), Pagination.de(0, 2), null).block();
        var p1 = service.rechercher(criteres("prix", null, null), Pagination.de(1, 2), null).block();
        assertThat(p0.total()).isEqualTo(3);
        assertThat(p0.pages()).isEqualTo(2);
        assertThat(p1.contenu()).extracting(e -> e.offre().pharmacie().getId()).containsExactly(1L);
        verify(recherches, times(1)).save(any());
    }

    @Test
    void lesCriteresIncoherentsSontRefuses() {
        StepVerifier.create(service.rechercher(new Criteres("p", null, null, null, null, null), Pagination.de(0, 20), null))
                .expectError(IllegalArgumentException.class).verify();
        StepVerifier.create(service.rechercher(new Criteres("paracetamol", null, null, "distance", null, null),
                Pagination.de(0, 20), null)).expectErrorMatches(e -> e.getMessage().contains("position")).verify();
        StepVerifier.create(service.rechercher(new Criteres("paracetamol", null, null, null, 5.0, null),
                Pagination.de(0, 20), null)).expectErrorMatches(e -> e.getMessage().contains("rayon")).verify();
        StepVerifier.create(service.rechercher(new Criteres("paracetamol", 3.89, null, null, null, null),
                Pagination.de(0, 20), null)).expectError(IllegalArgumentException.class).verify();
        verify(recherches, never()).save(any());
    }
}
