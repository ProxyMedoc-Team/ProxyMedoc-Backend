package com.yowyob.proxymedoc.application.service;

import static com.yowyob.proxymedoc.domain.model.Fixtures.admin;
import static com.yowyob.proxymedoc.domain.model.Fixtures.medicament;
import static com.yowyob.proxymedoc.domain.model.Fixtures.patient;
import static com.yowyob.proxymedoc.domain.model.Fixtures.pharmacien;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import com.yowyob.proxymedoc.application.port.out.MessageReservationRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.ReservationRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.MessageReservation;
import com.yowyob.proxymedoc.domain.model.Reservation;
import com.yowyob.proxymedoc.domain.model.StatutReservation;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.MessageRecu;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

/** MSG-01 : seuls les participants lisent et écrivent ; la conversation ferme 30 jours après la fin. */
class MessageReservationServiceTest {

    private ReservationRepositoryPort reservations;
    private MessageReservationRepositoryPort messages;
    private EvenementsPort evenements;
    private MessageReservationService service;
    private Reservation reservation;

    @BeforeEach
    void setUp() {
        reservations = mock(ReservationRepositoryPort.class);
        messages = mock(MessageReservationRepositoryPort.class);
        evenements = mock(EvenementsPort.class);
        service = new MessageReservationService(reservations, messages, evenements);
        reservation = Reservation.creer(1L, medicament(5, 10L, "Amoxicilline", "500 mg"), 10L, 4, 1, null);
        reservation.setId(42L);
        when(reservations.findById(42L)).thenReturn(Mono.just(reservation));
        when(messages.save(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(messages.deLaReservation(42L)).thenReturn(Flux.empty());
        when(evenements.publier(any())).thenReturn(Mono.empty());
    }

    @Test
    void lePatientEcritALOfficineQuiEstPrevenue() {
        MessageReservation m = service.ecrire(patient(1), 42L, "  Je passe vers 18 h  ").block();
        assertThat(m.getCote()).isEqualTo(MessageReservation.Cote.PATIENT);
        assertThat(m.getTexte()).isEqualTo("Je passe vers 18 h");
        verify(evenements).publier(new MessageRecu(42L, 1L, 10L, true));
    }

    @Test
    void lOfficineRepondEtLePatientEstPrevenu() {
        MessageReservation m = service.ecrire(pharmacien(2, 10L), 42L, "C'est noté").block();
        assertThat(m.getCote()).isEqualTo(MessageReservation.Cote.OFFICINE);
        verify(evenements).publier(new MessageRecu(42L, 1L, 10L, false));
    }

    @Test
    void niLAdminNiUneAutreOfficineNiUnAutrePatientNYOntAcces() {
        StepVerifier.create(service.lire(admin(3), 42L)).expectError(IntrouvableException.class).verify();
        StepVerifier.create(service.lire(pharmacien(4, 11L), 42L)).expectError(IntrouvableException.class).verify();
        StepVerifier.create(service.ecrire(patient(9), 42L, "Bonjour")).expectError(IntrouvableException.class).verify();
        verify(messages, never()).save(any());
    }

    @Test
    void unMessageVideOuTropLongEstRefuse() {
        StepVerifier.create(service.ecrire(patient(1), 42L, "   ")).expectError(IllegalArgumentException.class).verify();
        StepVerifier.create(service.ecrire(patient(1), 42L, "x".repeat(MessageReservation.LONGUEUR_MAX + 1)))
                .expectError(IllegalArgumentException.class).verify();
    }

    @Test
    void laConversationFermeTrenteJoursApresLaFin() {
        reservation.setStatut(StatutReservation.RETIREE);
        reservation.setDateExpiration(LocalDate.now().minusDays(MessageReservation.JOURS_APRES_FIN + 1));
        StepVerifier.create(service.ecrire(patient(1), 42L, "Merci")).expectError(TransitionInterditeException.class).verify();
        assertThat(service.lire(patient(1), 42L).block().ouverte()).isFalse();

        reservation.setDateExpiration(LocalDate.now().minusDays(MessageReservation.JOURS_APRES_FIN - 1));
        assertThat(service.lire(patient(1), 42L).block().ouverte()).isTrue();
    }
}
