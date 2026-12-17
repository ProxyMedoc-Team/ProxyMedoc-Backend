package com.yowyob.proxymedoc.application.service;

import static com.yowyob.proxymedoc.domain.model.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.ReservationRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockageFichiersPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.Stock;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class CatalogueServiceTest {

    private MedicamentRepositoryPort medicaments;
    private StockRepositoryPort stocks;
    private ReservationRepositoryPort reservations;
    private CatalogueService service;

    @BeforeEach
    void setUp() {
        medicaments = mock(MedicamentRepositoryPort.class);
        stocks = mock(StockRepositoryPort.class);
        reservations = mock(ReservationRepositoryPort.class);
        PharmacieRepositoryPort pharmacies = mock(PharmacieRepositoryPort.class);
        service = new CatalogueService(medicaments, stocks, pharmacies, reservations, mock(StockageFichiersPort.class));
        when(pharmacies.findById(any())).thenReturn(Mono.just(pharmacie(10, StatutPharmacie.VALIDEE)));
        when(medicaments.save(any())).thenAnswer(inv -> {
            Medicament m = inv.getArgument(0);
            if (m.getId() == null) m.setId(77L);
            return Mono.just(m);
        });
        when(stocks.save(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(medicaments.findById(5L)).thenReturn(Mono.just(medicament(5, 10L, "Amoxicilline", "500 mg")));
    }

    @Test
    void laCreationAjouteAuCatalogueDuPharmacienAvecPrixEtStock() {
        Medicament fiche = new Medicament();
        fiche.setDenomination(" Doliprane ");
        fiche.setPharmacieId(999L);
        var f = service.creer(pharmacien(2, 10L), fiche, 12, 800.0, null, null).block();
        assertThat(f.medicament().getPharmacieId()).isEqualTo(10L);
        assertThat(f.medicament().getDenomination()).isEqualTo("Doliprane");
        assertThat(f.pharmacieNom()).isEqualTo("Pharmacie 10");
        ArgumentCaptor<Stock> stock = ArgumentCaptor.forClass(Stock.class);
        verify(stocks).save(stock.capture());
        assertThat(stock.getValue().getQuantiteDisponible()).isEqualTo(12);
        assertThat(stock.getValue().getPrixUnitaire()).isEqualTo(800.0);
    }

    @Test
    void sansPharmacieOnNePeutPasCreer() {
        StepVerifier.create(service.creer(patient(1), new Medicament(), 1, 1.0, null, null))
                .expectError(AccesRefuseException.class).verify();
    }

    @Test
    void unPharmacienNeModifiePasLeCatalogueDUnAutre() {
        StepVerifier.create(service.modifier(pharmacien(3, 99L), 5L, new Medicament()))
                .expectError(AccesRefuseException.class).verify();
    }

    @Test
    void lAdminPeutModererUneFiche() {
        Medicament corrige = new Medicament();
        corrige.setDenomination("Amoxicilline 500");
        assertThat(service.modifier(admin(9), 5L, corrige).block().medicament().getDenomination()).isEqualTo("Amoxicilline 500");
    }

    @Test
    void retirerGardeLaFicheSiDesReservationsYFontReference() {
        when(stocks.findByMedicamentIdAndPharmacieId(5L, 10L)).thenReturn(Mono.just(stock(1, 5L, 10L, 3, 100)));
        when(stocks.delete(any())).thenReturn(Mono.empty());
        when(reservations.existsByMedicamentId(5L)).thenReturn(Mono.just(true));
        service.retirer(pharmacien(2, 10L), 5L).block();
        verify(stocks).delete(any());
        verify(medicaments, never()).delete(any());
    }

    @Test
    void retirerRefuseUnStockEncoreReserve() {
        Stock bloque = stock(1, 5L, 10L, 3, 100);
        bloque.setQuantiteBloquee(2);
        when(stocks.findByMedicamentIdAndPharmacieId(5L, 10L)).thenReturn(Mono.just(bloque));
        StepVerifier.create(service.retirer(pharmacien(2, 10L), 5L))
                .expectErrorMatches(e -> e.getMessage().contains("réservations actives"))
                .verify();
        verify(stocks, never()).delete(any());
    }

    @Test
    void lesSuggestionsIgnorentLesAccentsEtDedoublonnent() {
        when(medicaments.findAll()).thenReturn(Flux.just(
                medicament(1, 10L, "Paracétamol", "500 mg"),
                medicament(2, 11L, "Paracetamol", "500 mg"),
                medicament(3, 11L, "Ibuprofène", "400 mg")));
        assertThat(service.suggestions("paracetamol 500").block()).hasSize(1);
    }
}
