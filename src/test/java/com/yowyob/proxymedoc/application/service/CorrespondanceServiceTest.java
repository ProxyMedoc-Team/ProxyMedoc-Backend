package com.yowyob.proxymedoc.application.service;

import static com.yowyob.proxymedoc.domain.model.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsUseCase;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsUseCase.PrescriptionDetaillee;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.model.LignePrescription;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.ProduitReference;
import com.yowyob.proxymedoc.domain.model.Stock;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class CorrespondanceServiceTest {

    private static final long OFFICINE = 7L;

    private MedicamentRepositoryPort medicaments;
    private StockRepositoryPort stocks;
    private PrescriptionsUseCase prescriptions;
    private CorrespondanceService service;

    /** Ligne prescrite sur le médicament 3 d'une autre officine : « Amoxicilline 500 mg gélule ». */
    private final LignePrescription ligne = LignePrescription.creer(UUID.randomUUID(), 1,
            new ProduitReference(3L, "Amoxicilline", "gélule", "500 mg", true), "1 x 3/j", "7 j", 2, "boîte");

    @BeforeEach
    void preparer() {
        medicaments = mock(MedicamentRepositoryPort.class);
        stocks = mock(StockRepositoryPort.class);
        prescriptions = mock(PrescriptionsUseCase.class);
        service = new CorrespondanceService(medicaments, stocks, prescriptions);
    }

    private static Medicament fiche(long id, String denomination, String dosage, String forme) {
        Medicament m = medicament(id, OFFICINE, denomination, dosage);
        m.setFormeGalenique(forme);
        return m;
    }

    private void catalogue(List<Medicament> fiches, List<Stock> offres) {
        when(medicaments.findByPharmacieId(OFFICINE)).thenReturn(Flux.fromIterable(fiches));
        when(stocks.findByPharmacieId(OFFICINE)).thenReturn(Flux.fromIterable(offres));
    }

    @Test
    void memeProduitSaisiAutrementDansUnAutreCatalogue() {
        catalogue(List.of(fiche(20, "AMOXICILLINE", "500mg", "Gelule"), fiche(21, "Amoxicilline", "1 g", "gélule")),
                List.of(stock(1, 20L, OFFICINE, 8, 1500), stock(2, 21L, OFFICINE, 8, 2500)));
        StepVerifier.create(service.offreCorrespondante(OFFICINE, ligne))
                .expectNextMatches(o -> o.medicament().getId() == 20L && o.stock().getPrixUnitaire() == 1500)
                .verifyComplete();
    }

    @Test
    void offreDesactiveeOuAbsenteIgnoree() {
        Stock inactive = stock(1, 20L, OFFICINE, 8, 1500);
        inactive.desactiver();
        catalogue(List.of(fiche(20, "Amoxicilline", "500 mg", "gélule"), fiche(22, "Amoxicilline", "500 mg", "gélule")),
                List.of(inactive));
        StepVerifier.create(service.offreCorrespondante(OFFICINE, ligne)).verifyComplete();
    }

    @Test
    void doublonsAnciens_laFicheDesigneeEstPrefereeSinonLaPlusAncienne() {
        List<Medicament> fiches = List.of(fiche(30, "Amoxicilline", "500 mg", "gélule"),
                fiche(3, "Amoxicilline", "500 mg", "gélule"), fiche(25, "amoxicilline", "500mg", "gelule"));
        List<Stock> offres = List.of(stock(1, 30L, OFFICINE, 1, 1), stock(2, 3L, OFFICINE, 1, 1), stock(3, 25L, OFFICINE, 1, 1));
        catalogue(fiches, offres);
        StepVerifier.create(service.offreCorrespondante(OFFICINE, ligne))
                .expectNextMatches(o -> o.medicament().getId() == 3L).verifyComplete();

        catalogue(List.of(fiches.get(0), fiches.get(2)), List.of(offres.get(0), offres.get(2)));
        StepVerifier.create(service.offreCorrespondante(OFFICINE, ligne))
                .expectNextMatches(o -> o.medicament().getId() == 25L).verifyComplete();
    }

    @Test
    void correspondancesPourLOfficineDestinataire() {
        UUID id = UUID.randomUUID();
        var officine = pharmacien(50, OFFICINE);
        var detail = new PrescriptionDetaillee(null, List.of(ligne), null, null, null, null, null);
        when(prescriptions.obtenir(eq(id), any())).thenReturn(Mono.just(detail));
        catalogue(List.of(fiche(20, "Amoxicilline", "500 mg", "gélule")), List.of(stock(1, 20L, OFFICINE, 8, 1500)));
        StepVerifier.create(service.correspondances(id, officine))
                .assertNext(l -> {
                    assertThat(l).hasSize(1);
                    assertThat(l.get(0).ligne()).isSameAs(ligne);
                    assertThat(l.get(0).offre().medicament().getId()).isEqualTo(20L);
                })
                .verifyComplete();
    }

    @Test
    void horsContexteOfficineRefuse() {
        StepVerifier.create(service.correspondances(UUID.randomUUID(), patient(1)))
                .expectError(AccesRefuseException.class).verify();
        verify(prescriptions, never()).obtenir(any(), any());
    }
}
