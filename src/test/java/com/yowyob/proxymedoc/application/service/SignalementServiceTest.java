package com.yowyob.proxymedoc.application.service;

import static com.yowyob.proxymedoc.domain.model.Fixtures.admin;
import static com.yowyob.proxymedoc.domain.model.Fixtures.medicament;
import static com.yowyob.proxymedoc.domain.model.Fixtures.patient;
import static com.yowyob.proxymedoc.domain.model.Fixtures.pharmacie;
import static com.yowyob.proxymedoc.domain.model.Fixtures.pharmacien;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.application.port.in.SignalementsUseCase.DemandeSignalement;
import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.SignalementRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.RoleOfficine;
import com.yowyob.proxymedoc.domain.model.Signalement;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import com.yowyob.proxymedoc.domain.model.evenement.Cible;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

/** SIG-01 : officine validée, offre de son catalogue, traitement unique par l'officine visée. */
class SignalementServiceTest {

    private SignalementRepositoryPort signalements;
    private PharmacieRepositoryPort pharmacies;
    private MedicamentRepositoryPort medicaments;
    private EvenementsPort evenements;
    private SignalementService service;

    @BeforeEach
    void setUp() {
        signalements = mock(SignalementRepositoryPort.class);
        pharmacies = mock(PharmacieRepositoryPort.class);
        medicaments = mock(MedicamentRepositoryPort.class);
        evenements = mock(EvenementsPort.class);
        service = new SignalementService(signalements, pharmacies, medicaments, evenements, AuditMetierTestSupport.succes());
        when(pharmacies.findById(10L)).thenReturn(Mono.just(pharmacie(10, StatutPharmacie.VALIDEE)));
        when(pharmacies.findById(11L)).thenReturn(Mono.just(pharmacie(11, StatutPharmacie.SUSPENDUE)));
        when(pharmacies.findById(99L)).thenReturn(Mono.empty());
        when(medicaments.findById(5L)).thenReturn(Mono.just(medicament(5, 10L, "Amoxicilline", "500 mg")));
        when(medicaments.findById(6L)).thenReturn(Mono.just(medicament(6, 12L, "Doliprane", "1 g")));
        when(signalements.save(any())).thenAnswer(inv -> {
            Signalement s = inv.getArgument(0);
            s.setId(9L);
            return Mono.just(s);
        });
        when(signalements.traiter(any())).thenReturn(Mono.just(true));
        when(evenements.publier(any())).thenReturn(Mono.empty());
    }

    private Signalement ouvert() {
        Signalement s = Signalement.signaler(patient(1), 10L, Signalement.Type.PRIX, null, "Prix faux", LocalDateTime.now());
        s.setId(9L);
        return s;
    }

    @Test
    void lePatientSignaleEtLOfficineEstPreveneSansSonIdentite() {
        Signalement s = service.signaler(patient(1), new DemandeSignalement(10L, "stock", 5L, "Plus en rayon")).block();
        assertThat(s.getType()).isEqualTo(Signalement.Type.STOCK);
        verify(evenements).publier(argThat(Notifie.vers(Notifie.officine(10), TypeNotification.SIGNALEMENT, "n°9")));
        verify(evenements, never()).publier(argThat(Notifie.versGenre(Cible.Compte.class)));
        verify(evenements, never()).publier(argThat(Notifie.texte("Awa")));
    }

    @Test
    void officineAbsenteOuNonValideeEtOffreDUneAutreOfficineDonnent404() {
        StepVerifier.create(service.signaler(patient(1), new DemandeSignalement(99L, "PRIX", null, "x")))
                .expectError(IntrouvableException.class).verify();
        StepVerifier.create(service.signaler(patient(1), new DemandeSignalement(11L, "PRIX", null, "x")))
                .expectError(IntrouvableException.class).verify();
        StepVerifier.create(service.signaler(patient(1), new DemandeSignalement(10L, "PRIX", 6L, "x")))
                .expectError(IntrouvableException.class).verify();
        verify(signalements, never()).save(any());
    }

    @Test
    void seulUnPatientSignale() {
        StepVerifier.create(service.signaler(pharmacien(2, 10L), new DemandeSignalement(10L, "PRIX", null, "x")))
                .expectError(AccesRefuseException.class).verify();
        StepVerifier.create(service.signaler(admin(3), new DemandeSignalement(10L, "PRIX", null, "x")))
                .expectError(AccesRefuseException.class).verify();
    }

    @Test
    void lePreparateurDeLOfficineTraiteEtLePatientEstPrevenu() {
        when(signalements.findById(9L)).thenReturn(Mono.just(ouvert()));
        var preparateur = patient(5).enContexte(Role.PHARMACIE, 10L, RoleOfficine.PREPARATEUR);
        Signalement s = service.traiter(preparateur, 9L, "Prix corrigé").block();
        assertThat(s.getStatut()).isEqualTo(Signalement.Statut.TRAITE);
        verify(evenements).publier(argThat(Notifie.vers(Notifie.compte(1), TypeNotification.SIGNALEMENT, "n°9")));
    }

    @Test
    void uneAutreOfficineNeVoitPasLeSignalementEtUnDoubleTraitementEstRefuse() {
        when(signalements.findById(9L)).thenReturn(Mono.just(ouvert()));
        StepVerifier.create(service.traiter(pharmacien(4, 11L), 9L, "Non"))
                .expectError(IntrouvableException.class).verify();

        when(signalements.traiter(any())).thenReturn(Mono.just(false));
        StepVerifier.create(service.traiter(pharmacien(2, 10L), 9L, "Corrigé"))
                .expectError(TransitionInterditeException.class).verify();
        verify(evenements, never()).publier(argThat(Notifie.versGenre(Cible.Compte.class)));
    }
}
