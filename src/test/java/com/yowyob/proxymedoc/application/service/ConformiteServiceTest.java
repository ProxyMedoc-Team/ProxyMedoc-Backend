package com.yowyob.proxymedoc.application.service;

import com.yowyob.proxymedoc.domain.model.Pagination;
import static com.yowyob.proxymedoc.domain.model.Fixtures.admin;
import static com.yowyob.proxymedoc.domain.model.Fixtures.patient;
import static com.yowyob.proxymedoc.domain.model.Fixtures.pharmacien;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import com.yowyob.proxymedoc.application.port.in.AlertesUseCase;
import com.yowyob.proxymedoc.application.port.in.ConformiteUseCase.ExportPatient;
import com.yowyob.proxymedoc.application.port.in.MessagesReservationUseCase;
import com.yowyob.proxymedoc.application.port.in.MessagesReservationUseCase.Conversation;
import com.yowyob.proxymedoc.application.port.in.NotificationsUseCase;
import com.yowyob.proxymedoc.application.port.in.OrdonnancesUseCase;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsUseCase;
import com.yowyob.proxymedoc.application.port.in.ReservationsUseCase;
import com.yowyob.proxymedoc.application.port.in.ReservationsUseCase.ReservationDetaillee;
import com.yowyob.proxymedoc.application.port.out.AnonymisationPort;
import com.yowyob.proxymedoc.application.port.out.BoiteReceptionPort.Lecteur;
import com.yowyob.proxymedoc.application.port.out.DemandeEffacementRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import com.yowyob.proxymedoc.application.port.out.RecusPort;
import com.yowyob.proxymedoc.application.port.out.SignalementRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.DemandeEffacement;
import com.yowyob.proxymedoc.domain.model.Fixtures;
import com.yowyob.proxymedoc.domain.model.MessageReservation;
import com.yowyob.proxymedoc.domain.model.Reservation;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.EffacementDemande;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

/** CNF-01 / CNF-02 : export limité au patient, effacement motivé qui anonymise en une transaction. */
class ConformiteServiceTest {

    private UtilisateurRepositoryPort utilisateurs;
    private DemandeEffacementRepositoryPort demandes;
    private AnonymisationPort anonymisation;
    private EvenementsPort evenements;
    private PrescriptionsUseCase prescriptions;
    private OrdonnancesUseCase ordonnancesPapier;
    private ReservationsUseCase reservations;
    private MessagesReservationUseCase messages;
    private AlertesUseCase alertes;
    private NotificationsUseCase notifications;
    private SignalementRepositoryPort signalements;
    private RecusPort recus;
    private ConformiteService service;

    @BeforeEach
    void setUp() {
        utilisateurs = mock(UtilisateurRepositoryPort.class);
        demandes = mock(DemandeEffacementRepositoryPort.class);
        signalements = mock(SignalementRepositoryPort.class);
        anonymisation = mock(AnonymisationPort.class);
        recus = mock(RecusPort.class);
        evenements = mock(EvenementsPort.class);
        prescriptions = mock(PrescriptionsUseCase.class);
        ordonnancesPapier = mock(OrdonnancesUseCase.class);
        reservations = mock(ReservationsUseCase.class);
        messages = mock(MessagesReservationUseCase.class);
        alertes = mock(AlertesUseCase.class);
        notifications = mock(NotificationsUseCase.class);
        service = new ConformiteService(utilisateurs, demandes, signalements, anonymisation, recus, evenements,
                prescriptions, ordonnancesPapier, reservations, messages, alertes, notifications, AuditMetierTestSupport.succes());
        when(demandes.save(any())).thenAnswer(inv -> {
            DemandeEffacement d = inv.getArgument(0);
            if (d.getId() == null) {
                d.setId(6L);
            }
            return Mono.just(d);
        });
        when(evenements.publier(any())).thenReturn(Mono.empty());
        when(utilisateurs.save(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(anonymisation.effacerDonneesPatient(any(), any())).thenReturn(Mono.empty());
    }

    private DemandeEffacement enAttente(long patientId) {
        DemandeEffacement d = DemandeEffacement.demander(patient(patientId), null, LocalDateTime.now());
        d.setId(6L);
        return d;
    }

    @Test
    void lePatientDemandeLEffacementEtLesAdminsSontPrevenus() {
        when(demandes.duPatient(1L)).thenReturn(Flux.empty());
        DemandeEffacement d = service.demanderEffacement(patient(1), "Je quitte le service").block();
        assertThat(d.getStatut()).isEqualTo(DemandeEffacement.Statut.EN_ATTENTE);
        verify(evenements).publier(new EffacementDemande(6L));
        verify(evenements).publier(argThat(Notifie.vers(Notifie.admins(), TypeNotification.ADMIN, "n°6")));
    }

    @Test
    void uneSeuleDemandeEnAttenteParPatient() {
        when(demandes.duPatient(1L)).thenReturn(Flux.just(enAttente(1)));
        StepVerifier.create(service.demanderEffacement(patient(1), null))
                .expectError(TransitionInterditeException.class).verify();
        verify(demandes, never()).save(any());
    }

    @Test
    void seulUnPatientDemandeEtSeulUnAdminDecide() {
        StepVerifier.create(service.demanderEffacement(pharmacien(2, 10L), null))
                .expectError(AccesRefuseException.class).verify();
        StepVerifier.create(service.decider(patient(1), 6L, "ACCEPTER", "ok"))
                .expectError(AccesRefuseException.class).verify();
        StepVerifier.create(service.effacements(pharmacien(2, 10L), null, Pagination.de(0, 20)))
                .expectError(AccesRefuseException.class).verify();
        verify(anonymisation, never()).effacerDonneesPatient(any(), any());
    }

    @Test
    void accepterAnonymiseLeCompteEtEffaceLesDonneesNonConservees() {
        Utilisateur compte = patient(1);
        compte.setTelephone("+237 699 00 00 00");
        when(demandes.findById(6L)).thenReturn(Mono.just(enAttente(1)));
        when(utilisateurs.findById(1L)).thenReturn(Mono.just(compte));

        DemandeEffacement d = service.decider(admin(3), 6L, "accepter", "Aucune obligation de conservation").block();

        assertThat(d.getStatut()).isEqualTo(DemandeEffacement.Statut.ACCEPTEE);
        ArgumentCaptor<Utilisateur> sauve = ArgumentCaptor.forClass(Utilisateur.class);
        verify(utilisateurs).save(sauve.capture());
        assertThat(sauve.getValue().estAnonymise()).isTrue();
        assertThat(sauve.getValue().getTelephone()).isNull();
        verify(anonymisation).effacerDonneesPatient(eq(1L), any());
        // Pas de notification : le compte ne peut plus se connecter.
        verify(evenements, never()).publier(any());
    }

    @Test
    void refuserPrevientLePatientSansAnonymiser() {
        when(demandes.findById(6L)).thenReturn(Mono.just(enAttente(1)));
        DemandeEffacement d = service.decider(admin(3), 6L, "REFUSER", "Délivrance en cours").block();
        assertThat(d.getStatut()).isEqualTo(DemandeEffacement.Statut.REFUSEE);
        verify(evenements).publier(argThat(Notifie.vers(Notifie.compte(1), TypeNotification.COMPTE, "refusée")));
        verify(utilisateurs, never()).save(any());
        verify(anonymisation, never()).effacerDonneesPatient(any(), any());
    }

    @Test
    void uneDecisionInconnueOuSansMotifEstRefusee() {
        when(demandes.findById(6L)).thenReturn(Mono.just(enAttente(1)));
        StepVerifier.create(service.decider(admin(3), 6L, "PEUT-ETRE", "x"))
                .expectError(IllegalArgumentException.class).verify();
        StepVerifier.create(service.decider(admin(3), 6L, "ACCEPTER", " "))
                .expectError(IllegalArgumentException.class).verify();
        verify(anonymisation, never()).effacerDonneesPatient(any(), any());
    }

    @Test
    void lExportRassembleLesDonneesDuPatientEtLesMessagesDeSesReservations() {
        Utilisateur p = patient(1);
        Reservation r = Reservation.creer(1L, Fixtures.medicament(5, 10L, "Amoxicilline", "500 mg"), 10L, 2, 1, null);
        r.setId(42L);
        MessageReservation msg = new MessageReservation();
        msg.setTexte("Je passe à 18 h");
        when(prescriptions.lister(eq(p), any(), any(), eq(Pagination.de(0, Pagination.TAILLE_MAX)))).thenReturn(Mono.just(new Page<>(List.of(), 0, 100, 0)));
        when(ordonnancesPapier.lister(p)).thenReturn(Flux.empty());
        when(reservations.lister(p)).thenReturn(Flux.just(new ReservationDetaillee(r, "Amoxicilline", "Pharmacie 10", null)));
        when(messages.lire(p, 42L)).thenReturn(Mono.just(new Conversation(List.of(msg), true)));
        when(alertes.mesAlertes(p)).thenReturn(Mono.just(List.of()));
        when(signalements.duPatient(1L)).thenReturn(Flux.empty());
        when(demandes.duPatient(1L)).thenReturn(Flux.empty());
        when(notifications.mesNotifications(any(), eq(false), any())).thenReturn(Mono.just(new Page<>(List.of(), 0, 100, 0)));
        when(recus.duPatient(1L)).thenReturn(Flux.empty());

        ExportPatient e = service.exporter(new Lecteur(p, "jeton")).block();

        assertThat(e.profil()).isSameAs(p);
        assertThat(e.reservations()).hasSize(1);
        assertThat(e.messages().get(42L)).containsExactly(msg);
        assertThat(e.recus()).isEmpty();
    }

    @Test
    void seulUnPatientExporteSesDonnees() {
        StepVerifier.create(service.exporter(new Lecteur(pharmacien(2, 10L), "jeton")))
                .expectError(AccesRefuseException.class).verify();
        StepVerifier.create(service.exporter(new Lecteur(admin(3), "jeton")))
                .expectError(AccesRefuseException.class).verify();
    }
}
