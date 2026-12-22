package com.yowyob.proxymedoc.adapter.out.catalogue;

import static com.yowyob.proxymedoc.domain.model.Fixtures.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.Stock;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class ReferentielMedicamentAdapterTest {

    private MedicamentRepositoryPort medicaments;
    private StockRepositoryPort stocks;
    private PharmacieRepositoryPort pharmacies;
    private ReferentielMedicamentAdapter referentiel;

    @BeforeEach
    void preparer() {
        medicaments = mock(MedicamentRepositoryPort.class);
        stocks = mock(StockRepositoryPort.class);
        pharmacies = mock(PharmacieRepositoryPort.class);
        referentiel = new ReferentielMedicamentAdapter(medicaments, stocks, pharmacies);
        when(medicaments.findById(3L)).thenReturn(Mono.just(medicament(3, 5L, "Amoxicilline", "500 mg")));
        when(stocks.findByMedicamentIdAndPharmacieId(3L, 5L)).thenReturn(Mono.just(stock(9, 3L, 5L, 10, 1500)));
        when(pharmacies.findById(5L)).thenReturn(Mono.just(pharmacie(5, StatutPharmacie.VALIDEE)));
    }

    @Test
    void medicamentActifDuneOfficineValidee() {
        StepVerifier.create(referentiel.trouver(3L))
                .expectNextMatches(p -> p.id() == 3L && p.denomination().equals("Amoxicilline")
                        && p.dosage().equals("500 mg"))
                .verifyComplete();
    }

    @Test
    void offreDesactiveeIgnoree() {
        Stock s = stock(9, 3L, 5L, 10, 1500);
        s.desactiver();
        when(stocks.findByMedicamentIdAndPharmacieId(3L, 5L)).thenReturn(Mono.just(s));
        StepVerifier.create(referentiel.trouver(3L)).verifyComplete();
    }

    @Test
    void sansOffreIgnore() {
        when(stocks.findByMedicamentIdAndPharmacieId(3L, 5L)).thenReturn(Mono.empty());
        StepVerifier.create(referentiel.trouver(3L)).verifyComplete();
    }

    @Test
    void officineNonValideeIgnoree() {
        for (StatutPharmacie statut : new StatutPharmacie[] {
                StatutPharmacie.EN_ATTENTE, StatutPharmacie.SUSPENDUE, StatutPharmacie.REJETEE }) {
            when(pharmacies.findById(5L)).thenReturn(Mono.just(pharmacie(5, statut)));
            StepVerifier.create(referentiel.trouver(3L)).verifyComplete();
        }
    }

    @Test
    void medicamentSansOfficineOuInconnu() {
        when(medicaments.findById(4L)).thenReturn(Mono.just(medicament(4, null, "Orphelin", null)));
        StepVerifier.create(referentiel.trouver(4L)).verifyComplete();
        when(medicaments.findById(8L)).thenReturn(Mono.empty());
        StepVerifier.create(referentiel.trouver(8L)).verifyComplete();
        StepVerifier.create(referentiel.trouver(null)).verifyComplete();
    }
}
