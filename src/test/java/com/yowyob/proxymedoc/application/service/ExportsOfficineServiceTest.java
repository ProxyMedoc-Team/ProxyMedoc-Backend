package com.yowyob.proxymedoc.application.service;

import static com.yowyob.proxymedoc.domain.model.Fixtures.medicament;
import static com.yowyob.proxymedoc.domain.model.Fixtures.patient;
import static com.yowyob.proxymedoc.domain.model.Fixtures.pharmacien;
import static com.yowyob.proxymedoc.domain.model.Fixtures.stock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.RecusPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.model.LigneRecu;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.RoleOfficine;
import com.yowyob.proxymedoc.domain.service.Csv;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

/** CNF-03 : exports de l'officine du titulaire, jamais d'une autre. */
class ExportsOfficineServiceTest {

    private StockRepositoryPort stocks;
    private MedicamentRepositoryPort medicaments;
    private RecusPort recus;
    private ExportsOfficineService service;

    @BeforeEach
    void setUp() {
        stocks = mock(StockRepositoryPort.class);
        medicaments = mock(MedicamentRepositoryPort.class);
        recus = mock(RecusPort.class);
        service = new ExportsOfficineService(stocks, medicaments, recus);
        when(stocks.findByPharmacieId(10L)).thenReturn(Flux.just(stock(1, 5L, 10L, 12, 1500), stock(2, 6L, 10L, 3, 800)));
        when(medicaments.findByPharmacieId(10L)).thenReturn(Flux.just(
                medicament(5, 10L, "Paracétamol", "500 mg"), medicament(6, 10L, "=Amoxicilline", "1 g")));
    }

    @Test
    void leTitulaireExporteLeStockDeSonOfficineTrieParNom() {
        String csv = service.stockCsv(pharmacien(2, 10L)).block();
        assertThat(csv).startsWith(Csv.BOM + String.join(";", ExportsOfficineService.ENTETE_STOCK) + "\r\n");
        String[] lignes = csv.substring(1).split("\r\n");
        assertThat(lignes).hasSize(3);
        // Formule neutralisée et triée sur le texte (« '= » avant « P »).
        assertThat(lignes[1]).startsWith("6;'=Amoxicilline;1 g;");
        assertThat(lignes[2]).startsWith("5;Paracétamol;500 mg;");
        assertThat(lignes[2]).contains(";12;0;12;");
    }

    @Test
    void niLePreparateurNiUnPatientNExportent() {
        var preparateur = patient(5).enContexte(Role.PHARMACIE, 10L, RoleOfficine.PREPARATEUR);
        StepVerifier.create(service.stockCsv(preparateur)).expectError(AccesRefuseException.class).verify();
        StepVerifier.create(service.stockCsv(patient(1))).expectError(AccesRefuseException.class).verify();
        StepVerifier.create(service.recusCsv(preparateur, null, null)).expectError(AccesRefuseException.class).verify();
        verify(stocks, never()).findByPharmacieId(any());
    }

    @Test
    void lesRecusNeSortentQuePourLOfficineDuTitulaireEtSansIdentitePatient() {
        LocalDateTime le = LocalDateTime.of(2027, 1, 10, 9, 0);
        when(recus.deLOfficine(10L, null, null)).thenReturn(Flux.just(
                new LigneRecu("REC-2", le.plusDays(1), 10L, "Pharmacie 10", 1L, 42L, "Paracétamol 500 mg", 2, 1500, 3000),
                new LigneRecu("REC-X", le, 11L, "Autre", 1L, 43L, "Doliprane", 1, 900, 900),
                new LigneRecu("REC-1", le, 10L, "Pharmacie 10", 1L, 41L, "Amoxicilline 1 g", 1, 800, 800)));

        String csv = service.recusCsv(pharmacien(2, 10L), null, null).block();

        String[] lignes = csv.substring(1).split("\r\n");
        assertThat(lignes).hasSize(3);
        assertThat(lignes[1]).startsWith("REC-1;");
        assertThat(lignes[2]).startsWith("REC-2;");
        assertThat(csv).doesNotContain("REC-X").doesNotContain("patient");
    }

    @Test
    void unePeriodeInverseeEstRefusee() {
        StepVerifier.create(service.recusCsv(pharmacien(2, 10L), LocalDate.of(2027, 2, 1), LocalDate.of(2027, 1, 1)))
                .expectError(IllegalArgumentException.class).verify();
    }
}
