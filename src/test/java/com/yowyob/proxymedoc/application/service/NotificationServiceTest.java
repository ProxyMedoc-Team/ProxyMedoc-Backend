package com.yowyob.proxymedoc.application.service;

import static com.yowyob.proxymedoc.domain.model.Fixtures.patient;
import static com.yowyob.proxymedoc.domain.model.Fixtures.pharmacien;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.application.port.out.BoiteReceptionPort;
import com.yowyob.proxymedoc.application.port.out.EnvoiNotificationPort;
import com.yowyob.proxymedoc.application.port.out.MembreOfficineRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.model.DecisionAgrement;
import com.yowyob.proxymedoc.domain.model.StatutReservation;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.model.evenement.EvenementSortant;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.AgrementDecide;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.ReservationChangee;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.StockRevenu;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

/** Bloc 5, NOT-01 et NOT-03 : de l'événement au dépôt dans les boîtes, et au signal temps réel. */
class NotificationServiceTest {

    private EnvoiNotificationPort envoi;
    private UtilisateurRepositoryPort utilisateurs;
    private MembreOfficineRepositoryPort membres;
    private FluxNotifications temps;
    private NotificationService service;

    private final Utilisateur titulaire = pharmacien(2, 10L);
    private final Utilisateur preparateur = patient(6);

    @BeforeEach
    void setUp() {
        envoi = mock(EnvoiNotificationPort.class);
        utilisateurs = mock(UtilisateurRepositoryPort.class);
        membres = mock(MembreOfficineRepositoryPort.class);
        temps = new FluxNotifications();
        service = new NotificationService(envoi, mock(BoiteReceptionPort.class),
                new DestinatairesNotification(utilisateurs, membres), temps);
        when(envoi.envoyer(any(), any(), anyString(), anyString())).thenReturn(Mono.empty());
        when(utilisateurs.findByPharmacieId(10L)).thenReturn(Flux.just(titulaire));
        when(membres.utilisateursActifs(10L)).thenReturn(Flux.just(6L));
        when(utilisateurs.findById(6L)).thenReturn(Mono.just(preparateur));
        when(utilisateurs.findById(2L)).thenReturn(Mono.just(titulaire));
        when(utilisateurs.findById(1L)).thenReturn(Mono.just(patient(1)));
    }

    @Test
    void uneDemandeDeReservationVaAuTitulaireEtAuPersonnelActif() {
        service.recevoir(new EvenementSortant(77L, "ReservationChangee",
                new ReservationChangee(42L, 1L, 10L, StatutReservation.EN_ATTENTE, null), 0)).block();

        verify(envoi).envoyer(eq(titulaire), eq(TypeNotification.RESERVATION), contains("n°42"), eq("evt-77-2"));
        verify(envoi).envoyer(eq(preparateur), eq(TypeNotification.RESERVATION), contains("n°42"), eq("evt-77-6"));
        verify(envoi, never()).envoyer(org.mockito.ArgumentMatchers.argThat(u -> u.getId() == 1L), any(), anyString(), anyString());
    }

    @Test
    void unCompteNestPrevenuQuUneFoisParEvenement() {
        // Le demandeur (2) est aussi titulaire de l'officine : une seule notification.
        service.recevoir(new EvenementSortant(78L, "AgrementDecide",
                new AgrementDecide(10L, 2L, "Pharmacie 10", DecisionAgrement.VALIDER, null), 0)).block();

        verify(envoi, times(1)).envoyer(eq(titulaire), any(), anyString(), eq("evt-78-2"));
        verify(envoi, times(1)).envoyer(eq(preparateur), any(), anyString(), eq("evt-78-6"));
    }

    @Test
    void unEvenementSansNotificationNEnvoieRien() {
        service.recevoir(new EvenementSortant(79L, "StockRevenu", new StockRevenu(10L, 3L, 5L), 0)).block();
        verify(envoi, never()).envoyer(any(), any(), anyString(), anyString());
    }

    @Test
    void unEchecDEnvoiRemonteAuDistributeur() {
        when(envoi.envoyer(any(), any(), anyString(), anyString())).thenReturn(Mono.error(new IllegalStateException("Kernel")));
        StepVerifier.create(service.recevoir(new EvenementSortant(80L, "ReservationChangee",
                        new ReservationChangee(42L, 1L, 10L, StatutReservation.VALIDE, null), 0)))
                .expectError(IllegalStateException.class)
                .verify();
    }

    @Test
    void leDestinataireConnecteRecoitUnSignalSansLeMessage() {
        var lecteur = new BoiteReceptionPort.Lecteur(patient(1), "jeton");
        StepVerifier.create(service.flux(lecteur).take(1))
                .then(() -> service.recevoir(new EvenementSortant(81L, "ReservationChangee",
                        new ReservationChangee(42L, 1L, 10L, StatutReservation.VALIDE, null), 0)).block())
                .assertNext(s -> assertThat(s.type()).isEqualTo(TypeNotification.RESERVATION))
                .expectComplete()
                .verify(Duration.ofSeconds(5));
    }
}
