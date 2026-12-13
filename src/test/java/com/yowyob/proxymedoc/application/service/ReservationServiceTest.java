package com.yowyob.proxymedoc.application.service;

import static com.yowyob.proxymedoc.domain.model.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.application.port.in.ReservationsUseCase.ReservationDetaillee;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.ReservationRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.model.Reservation;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.StatutReservation;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class ReservationServiceTest {

    private ReservationRepositoryPort reservations;
    private MedicamentRepositoryPort medicaments;
    private PharmacieRepositoryPort pharmacies;
    private StockRepositoryPort stocks;
    private UtilisateurRepositoryPort utilisateurs;
    private Notificateur notificateur;
    private ReservationService service;
    private final Utilisateur patient = patient(1);

    @BeforeEach
    void setUp() {
        reservations = mock(ReservationRepositoryPort.class);
        medicaments = mock(MedicamentRepositoryPort.class);
        pharmacies = mock(PharmacieRepositoryPort.class);
        stocks = mock(StockRepositoryPort.class);
        utilisateurs = mock(UtilisateurRepositoryPort.class);
        notificateur = mock(Notificateur.class);
        service = new ReservationService(reservations, medicaments, pharmacies, stocks, utilisateurs, notificateur);

        when(medicaments.findById(5L)).thenReturn(Mono.just(medicament(5, 10L, "Amoxicilline", "500 mg")));
        when(medicaments.findAllById(any())).thenReturn(Flux.just(medicament(5, 10L, "Amoxicilline", "500 mg")));
        when(pharmacies.findById(10L)).thenReturn(Mono.just(pharmacie(10, StatutPharmacie.VALIDEE)));
        when(pharmacies.findAllById(any())).thenReturn(Flux.just(pharmacie(10, StatutPharmacie.VALIDEE)));
        when(utilisateurs.findAllById(any())).thenReturn(Flux.just(patient));
        when(stocks.findByMedicamentIdAndPharmacieId(5L, 10L)).thenReturn(Mono.just(stock(1, 5L, 10L, 4, 1500)));
        when(reservations.save(any())).thenAnswer(inv -> {
            Reservation r = inv.getArgument(0);
            if (r.getId() == null) r.setId(42L);
            return Mono.just(r);
        });
        when(notificateur.notifier(anyLong(), any(), any())).thenReturn(Mono.empty());
        when(notificateur.notifierPharmacie(anyLong(), any(), any())).thenReturn(Mono.empty());
    }

    @Test
    void laReservationGardeLaQuantiteEtPrevientLaPharmacie() {
        ReservationDetaillee d = service.creer(patient, 5L, 10L, 3, null).block();
        assertThat(d.reservation().getQuantite()).isEqualTo(3);
        assertThat(d.medicamentNom()).isEqualTo("Amoxicilline");
        assertThat(d.patientNom()).isEqualTo("Awa Patient1");
        verify(notificateur).notifierPharmacie(eq(10L), eq(TypeNotification.RESERVATION), contains("3 × Amoxicilline"));
    }

    @Test
    void uneQuantiteAuDelaDuStockEstRefusee() {
        StepVerifier.create(service.creer(patient, 5L, 10L, 5, null))
                .expectErrorMatches(e -> e instanceof IllegalArgumentException && e.getMessage().contains("Seulement 4"))
                .verify();
    }

    @Test
    void uneReservationDansUnePharmacieNonValideeEstRefusee() {
        when(pharmacies.findById(10L)).thenReturn(Mono.just(pharmacie(10, StatutPharmacie.EN_ATTENTE)));
        StepVerifier.create(service.creer(patient, 5L, 10L, 1, null))
                .expectErrorMatches(e -> e.getMessage().contains("introuvable"))
                .verify();
    }

    @Test
    void seulUnPatientPeutReserver() {
        StepVerifier.create(service.creer(pharmacien(2, 10L), 5L, 10L, 1, null))
                .expectError(AccesRefuseException.class)
                .verify();
    }

    @Test
    void laConfirmationPrevientLePatient() {
        Reservation r = Reservation.creer(1L, medicament(5, 10L, "Amoxicilline", "500 mg"), 10L, 4, 1, null);
        r.setId(42L);
        when(reservations.findById(42L)).thenReturn(Mono.just(r));
        service.changerStatut(42L, pharmacien(2, 10L), StatutReservation.VALIDE, null).block();
        verify(notificateur).notifier(eq(1L), eq(TypeNotification.RESERVATION), contains("est confirmée par Pharmacie 10"));
    }

    @Test
    void lesReservationsDepasseesExpirentEtLePatientEstPrevenu() {
        Reservation r = Reservation.creer(1L, medicament(5, 10L, "Amoxicilline", "500 mg"), 10L, 4, 1, null);
        r.setId(42L);
        r.setDateExpiration(LocalDate.now().minusDays(2));
        when(reservations.findByStatutInAndDateExpirationBefore(any(), any())).thenReturn(Flux.fromIterable(List.of(r)));
        assertThat(service.expirerEchues().block()).isEqualTo(1L);
        assertThat(r.getStatut()).isEqualTo(StatutReservation.EXPIREE);
        verify(notificateur).notifier(eq(1L), eq(TypeNotification.RESERVATION), contains("a expiré"));
    }
}
