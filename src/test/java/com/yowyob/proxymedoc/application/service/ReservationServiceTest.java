package com.yowyob.proxymedoc.application.service;

import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import static com.yowyob.proxymedoc.domain.model.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.AdditionalMatchers.and;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.reactive.TransactionalOperator;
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
    private EvenementsPort evenements;
    private ReservationService service;
    private final Utilisateur patient = patient(1);

    @BeforeEach
    void setUp() {
        reservations = mock(ReservationRepositoryPort.class);
        medicaments = mock(MedicamentRepositoryPort.class);
        pharmacies = mock(PharmacieRepositoryPort.class);
        stocks = mock(StockRepositoryPort.class);
        utilisateurs = mock(UtilisateurRepositoryPort.class);
        evenements = mock(EvenementsPort.class);
        when(evenements.publier(any())).thenReturn(Mono.empty());
        TransactionalOperator transaction = mock(TransactionalOperator.class);
        when(transaction.transactional(any(Mono.class))).thenAnswer(inv -> inv.getArgument(0));
        service = new ReservationService(reservations, medicaments, pharmacies, stocks, utilisateurs, evenements,
                transaction, AuditMetierTestSupport.succes());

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
        when(stocks.bloquer(anyLong(), anyLong(), anyInt())).thenReturn(Mono.just(true));
        when(stocks.liberer(anyLong(), anyLong(), anyInt())).thenReturn(Mono.empty());
        when(stocks.consommer(anyLong(), anyLong(), anyInt())).thenReturn(Mono.just(true));
    }

    private Reservation validee(int quantite) {
        Reservation r = Reservation.creer(1L, medicament(5, 10L, "Amoxicilline", "500 mg"), 10L, 4, quantite, null);
        r.setId(42L);
        r.changerStatut(pharmacien(2, 10L), StatutReservation.VALIDE, null);
        return r;
    }

    @Test
    void leRetraitSortLesUnitesBloqueesDuStock() {
        when(reservations.findById(42L)).thenReturn(Mono.just(validee(2)));

        service.changerStatut(42L, pharmacien(2, 10L), StatutReservation.RETIREE, null).block();

        verify(stocks).consommer(5L, 10L, 2);
        verify(stocks, never()).liberer(anyLong(), anyLong(), anyInt());
    }

    @Test
    void leRetraitEchoueSiLeStockNeContientPlusLesUnites() {
        when(reservations.findById(42L)).thenReturn(Mono.just(validee(2)));
        when(stocks.consommer(5L, 10L, 2)).thenReturn(Mono.just(false));

        StepVerifier.create(service.changerStatut(42L, pharmacien(2, 10L), StatutReservation.RETIREE, null))
                .expectErrorMatches(e -> e instanceof IllegalStateException && e.getMessage().contains("incohérent"))
                .verify();
    }

    @Test
    void unConflitNAnnulePasLesAutresExpirations() {
        Reservation enConflit = Reservation.creer(1L, medicament(5, 10L, "Amoxicilline", "500 mg"), 10L, 4, 1, null);
        enConflit.setId(41L);
        enConflit.setDateExpiration(LocalDate.now().minusDays(2));
        Reservation ok = Reservation.creer(1L, medicament(5, 10L, "Amoxicilline", "500 mg"), 10L, 4, 1, null);
        ok.setId(42L);
        ok.setDateExpiration(LocalDate.now().minusDays(2));
        when(reservations.findByStatutInAndDateExpirationBefore(any(), any())).thenReturn(Flux.just(enConflit, ok));
        when(reservations.save(enConflit)).thenReturn(Mono.error(new OptimisticLockingFailureException("conflit")));

        assertThat(service.expirerEchues().block()).isEqualTo(1L);
        verify(evenements).publier(argThat(Notifie.vers(Notifie.compte(1), TypeNotification.RESERVATION, "a expiré")));
    }

    @Test
    void laReservationGardeLaQuantiteEtPrevientLaPharmacie() {
        ReservationDetaillee d = service.creer(patient, 5L, 10L, 3, null).block();
        assertThat(d.reservation().getQuantite()).isEqualTo(3);
        assertThat(d.medicamentNom()).isEqualTo("Amoxicilline");
        assertThat(d.patientNom()).isEqualTo("Awa Patient1");
        verify(stocks).bloquer(5L, 10L, 3);
        verify(evenements).publier(argThat(Notifie.vers(Notifie.officine(10), TypeNotification.RESERVATION, "Nouvelle demande de réservation n°42")));
        verify(evenements, never()).publier(argThat(Notifie.texte("Amoxicilline")));
    }

    @Test
    void siLeStockChangeEntreTempsLaReservationEchoue() {
        when(stocks.bloquer(5L, 10L, 1)).thenReturn(Mono.just(false));
        StepVerifier.create(service.creer(patient, 5L, 10L, 1, null))
                .expectErrorMatches(e -> e instanceof IllegalArgumentException
                        && e.getMessage().contains("changé entre-temps"))
                .verify();
    }

    @Test
    void annulerLibereLeStockBloque() {
        Reservation r = Reservation.creer(1L, medicament(5, 10L, "Amoxicilline", "500 mg"), 10L, 4, 2, null);
        r.setId(42L);
        when(reservations.findById(42L)).thenReturn(Mono.just(r));

        service.changerStatut(42L, patient, StatutReservation.ANNULEE, null).block();

        verify(stocks).liberer(5L, 10L, 2);
    }

    @Test
    void uneQuantiteAuDelaDuStockEstRefusee() {
        StepVerifier.create(service.creer(patient, 5L, 10L, 5, null))
                .expectErrorMatches(e -> e instanceof IllegalArgumentException && e.getMessage().contains("Seulement 4"))
                .verify();
    }

    @Test
    void seulLeDisponibleCompteEtUneOffreNonPublieeNEstPasReservable() {
        var s = stock(1, 5L, 10L, 4, 1500);
        s.setQuantiteBloquee(3);
        when(stocks.findByMedicamentIdAndPharmacieId(5L, 10L)).thenReturn(Mono.just(s));
        StepVerifier.create(service.creer(patient, 5L, 10L, 2, null))
                .expectErrorMatches(e -> e instanceof IllegalArgumentException && e.getMessage().contains("Seulement 1"))
                .verify();
        var masque = stock(1, 5L, 10L, 4, 1500);
        masque.modifierOffre(null, false, null, null);
        when(stocks.findByMedicamentIdAndPharmacieId(5L, 10L)).thenReturn(Mono.just(masque));
        StepVerifier.create(service.creer(patient, 5L, 10L, 1, null)).expectError(IllegalArgumentException.class).verify();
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
        verify(evenements).publier(argThat(Notifie.vers(Notifie.compte(1), TypeNotification.RESERVATION, "n°42 est acceptée")));
    }

    @Test
    void lesReservationsDepasseesExpirentEtLePatientEstPrevenu() {
        Reservation r = Reservation.creer(1L, medicament(5, 10L, "Amoxicilline", "500 mg"), 10L, 4, 1, null);
        r.setId(42L);
        r.setDateExpiration(LocalDate.now().minusDays(2));
        when(reservations.findByStatutInAndDateExpirationBefore(any(), any())).thenReturn(Flux.fromIterable(List.of(r)));
        assertThat(service.expirerEchues().block()).isEqualTo(1L);
        assertThat(r.getStatut()).isEqualTo(StatutReservation.EXPIREE);
        verify(stocks).liberer(5L, 10L, 1);
        verify(evenements).publier(argThat(Notifie.vers(Notifie.compte(1), TypeNotification.RESERVATION, "a expiré")));
    }
}
