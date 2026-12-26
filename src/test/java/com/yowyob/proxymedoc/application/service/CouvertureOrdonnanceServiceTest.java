package com.yowyob.proxymedoc.application.service;

import static com.yowyob.proxymedoc.domain.model.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsUseCase;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsUseCase.PrescriptionDetaillee;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.LignePrescription;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Prescription;
import com.yowyob.proxymedoc.domain.model.ProduitReference;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.StatutPrescription;
import com.yowyob.proxymedoc.domain.model.Stock;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class CouvertureOrdonnanceServiceTest {

    private final UUID id = UUID.randomUUID();
    private final Utilisateur patient = patient(1);
    private PrescriptionsUseCase prescriptions;
    private PharmacieRepositoryPort pharmacies;
    private StockRepositoryPort stocks;
    private MedicamentRepositoryPort medicaments;
    private CouvertureOrdonnanceService service;
    private Prescription prescription;

    /** Ordonnance : 2 boîtes d'Amoxicilline 500 mg gélule, 1 flacon de Paracétamol 120 mg sirop. */
    private final LignePrescription amox = ligne(1, "Amoxicilline", "500 mg", "gélule", 2);
    private final LignePrescription para = ligne(2, "Paracétamol", "120 mg", "sirop", 1);

    private static LignePrescription ligne(int ordre, String nom, String dosage, String forme, int quantite) {
        LignePrescription l = LignePrescription.creer(UUID.randomUUID(), ordre,
                new ProduitReference((long) ordre, nom, forme, dosage, false), "1 par jour", null, quantite, "boîte");
        l.setId((long) ordre);
        return l;
    }

    private static Medicament fiche(long id, long officine, String nom, String dosage, String forme) {
        Medicament m = medicament(id, officine, nom, dosage);
        m.setFormeGalenique(forme);
        return m;
    }

    private static Pharmacie officine(long id, double lat, double lon) {
        Pharmacie p = pharmacie(id, StatutPharmacie.VALIDEE);
        p.setLatitude(lat);
        p.setLongitude(lon);
        return p;
    }

    /** Offre vendue à la boîte, comme les lignes de l'ordonnance. */
    private static Stock offre(long id, Long medicamentId, Long pharmacieId, int quantite, int prix) {
        Stock s = stock(id, medicamentId, pharmacieId, quantite, prix);
        s.definirUniteVente("Boîtes");
        return s;
    }

    @BeforeEach
    void preparer() {
        prescriptions = mock(PrescriptionsUseCase.class);
        pharmacies = mock(PharmacieRepositoryPort.class);
        stocks = mock(StockRepositoryPort.class);
        medicaments = mock(MedicamentRepositoryPort.class);
        service = new CouvertureOrdonnanceService(prescriptions, pharmacies, stocks, medicaments);
        prescription = new Prescription();
        prescription.setPatientId(1L);
        prescription.setStatut(StatutPrescription.EMISE);
        prescription.setDateExpiration(LocalDate.now().plusDays(30));
        when(prescriptions.obtenir(eq(id), any())).thenReturn(Mono.just(
                new PrescriptionDetaillee(prescription, List.of(amox, para), null, null, null, null, null)));
        // Officine 10 (proche) : tout, saisi autrement. Officine 20 (loin) : tout, moins cher.
        // Officine 30 : l'amoxicilline seulement. Officine 40 : amoxicilline mais 1 boîte seulement.
        // L'officine 99 n'est plus validée : écartée même si la requête la renvoyait.
        when(pharmacies.findAllById(any())).thenReturn(Flux.just(
                officine(10, 3.87, 11.52), officine(20, 4.05, 9.70), officine(30, 3.87, 11.52), officine(40, 3.87, 11.52),
                pharmacie(99, StatutPharmacie.SUSPENDUE)));
        when(stocks.findReservablesValideesParDenominations(any())).thenReturn(Flux.just(
                offre(1, 101L, 10L, 5, 1500), offre(2, 102L, 10L, 3, 900),
                offre(3, 201L, 20L, 9, 1000), offre(4, 202L, 20L, 9, 500),
                offre(5, 301L, 30L, 9, 1000),
                offre(6, 401L, 40L, 1, 1000),
                offre(7, 901L, 99L, 9, 1)));
        when(medicaments.findAllById(any())).thenReturn(Flux.just(
                fiche(101, 10, "AMOXICILLINE", "500mg", "Gelule"), fiche(102, 10, "paracetamol", "120 MG", "Sirop"),
                fiche(201, 20, "Amoxicilline", "500 mg", "gélule"), fiche(202, 20, "Paracétamol", "120 mg", "sirop"),
                fiche(301, 30, "Amoxicilline", "500 mg", "gélule"),
                fiche(401, 40, "Amoxicilline", "500 mg", "gélule"),
                fiche(901, 99, "Amoxicilline", "500 mg", "gélule")));
    }

    @Test
    void officinesCompletesDabord_parDistanceSansPosition_parPrix() {
        StepVerifier.create(service.couverture(id, patient, 3.87, 11.52, false))
                .assertNext(l -> {
                    assertThat(l).extracting(c -> c.pharmacie().getId()).containsExactly(10L, 20L);
                    assertThat(l.get(0).complete()).isTrue();
                    assertThat(l.get(0).prixTotal()).isEqualTo(2 * 1500 + 900);
                    assertThat(l.get(0).distanceKm()).isLessThan(0.01);
                })
                .verifyComplete();
        // Sans position : à couverture égale, la moins chère d'abord.
        StepVerifier.create(service.couverture(id, patient, null, null, false))
                .assertNext(l -> assertThat(l).extracting(c -> c.pharmacie().getId()).containsExactly(20L, 10L))
                .verifyComplete();
    }

    @Test
    void partielles_stockInsuffisantNeCouvrePas_officineNonValideeIgnoree() {
        StepVerifier.create(service.couverture(id, patient, 3.87, 11.52, true))
                .assertNext(l -> {
                    assertThat(l).extracting(c -> c.pharmacie().getId()).containsExactly(10L, 20L, 30L);
                    assertThat(l.get(2).complete()).isFalse();
                    assertThat(l.get(2).couvertes()).isEqualTo(1);
                })
                .verifyComplete();
    }

    @Test
    void lignesDejaDelivreesIgnorees() {
        para.setQuantiteDelivree(1);
        StepVerifier.create(service.couverture(id, patient, null, null, false))
                .assertNext(l -> {
                    assertThat(l).extracting(c -> c.pharmacie().getId()).containsExactly(20L, 30L, 10L);
                    assertThat(l.get(0).lignes()).hasSize(1);
                })
                .verifyComplete();
        // Seul le médicament restant à servir est cherché en base.
        verify(stocks).findReservablesValideesParDenominations(List.of("amoxicilline"));
    }

    @Test
    void neLitQueLesOffresDesMedicamentsDeLOrdonnance() {
        StepVerifier.create(service.couverture(id, patient, null, null, false)).expectNextCount(1).verifyComplete();
        verify(stocks).findReservablesValideesParDenominations(List.of("amoxicilline", "paracetamol"));
        verify(stocks, never()).findReservables();
        verify(pharmacies, never()).findByStatut(any());
    }

    @Test
    void reserveAuPatientEtAUneOrdonnanceActive() {
        StepVerifier.create(service.couverture(id, medecin(5), null, null, false)).expectError(AccesRefuseException.class).verify();
        verify(prescriptions, never()).obtenir(any(), any());
        StepVerifier.create(service.couverture(id, patient(2), null, null, false)).expectError(AccesRefuseException.class).verify();
        prescription.setStatut(StatutPrescription.ANNULEE);
        StepVerifier.create(service.couverture(id, patient, null, null, false)).expectError(TransitionInterditeException.class).verify();
        StepVerifier.create(service.couverture(id, patient, 3.87, null, false)).expectError(IllegalArgumentException.class).verify();
    }

    @Test
    void uneOffreDUneAutreUniteOuSansUniteNeCouvrePas() {
        // Officine 20 vend désormais l'amoxicilline au flacon, l'officine 30 n'a pas renseigné d'unité.
        Stock auFlacon = stock(3, 201L, 20L, 9, 1000);
        auFlacon.definirUniteVente("flacon");
        when(stocks.findReservablesValideesParDenominations(any())).thenReturn(Flux.just(
                offre(1, 101L, 10L, 5, 1500), offre(2, 102L, 10L, 3, 900),
                auFlacon, offre(4, 202L, 20L, 9, 500),
                stock(5, 301L, 30L, 9, 1000)));
        StepVerifier.create(service.couverture(id, patient, null, null, true))
                .assertNext(l -> {
                    assertThat(l).extracting(c -> c.pharmacie().getId()).containsExactly(10L, 20L);
                    assertThat(l.get(1).complete()).isFalse();
                    assertThat(l.get(1).lignes().get(0).couverte()).isFalse();
                    assertThat(l.get(1).lignes().get(1).couverte()).isTrue();
                })
                .verifyComplete();
    }
}
