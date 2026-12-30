package com.yowyob.proxymedoc.application.service;

import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import static org.mockito.ArgumentMatchers.argThat;
import static com.yowyob.proxymedoc.domain.model.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.application.port.out.GardeRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.HorairesRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.Garde;
import com.yowyob.proxymedoc.domain.model.PlageHoraire;
import com.yowyob.proxymedoc.domain.model.StatutGarde;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import com.yowyob.proxymedoc.domain.service.CalculOuverture;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class HoraireServiceTest {

    private HorairesRepositoryPort horaires;
    private GardeRepositoryPort gardes;
    private PharmacieRepositoryPort pharmacies;
    private EvenementsPort evenements;
    private HoraireService service;
    private final LocalDateTime demain = CalculOuverture.maintenant().plusDays(1).withHour(20).withMinute(0);

    @BeforeEach
    void setUp() {
        horaires = mock(HorairesRepositoryPort.class);
        gardes = mock(GardeRepositoryPort.class);
        pharmacies = mock(PharmacieRepositoryPort.class);
        evenements = mock(EvenementsPort.class);
        when(evenements.publier(any())).thenReturn(Mono.empty());
        service = new HoraireService(horaires, gardes, pharmacies, evenements, AuditMetierTestSupport.succes());
        when(pharmacies.findById(10L)).thenReturn(Mono.just(pharmacie(10, StatutPharmacie.VALIDEE)));
        when(pharmacies.findAllById(any())).thenReturn(Flux.just(pharmacie(10, StatutPharmacie.VALIDEE)));
        when(gardes.save(any())).thenAnswer(inv -> {
            Garde g = inv.getArgument(0);
            g.setId(7L);
            return Mono.just(g);
        });
    }

    private Garde garde(StatutGarde statut) {
        Garde g = Garde.demander(10L, demain, demain.plusHours(12), 2L, CalculOuverture.maintenant());
        g.setId(7L);
        g.setStatut(statut);
        return g;
    }

    @Test
    void uneDemandeDeGardeEstEnAttenteEtPrevientLesAdmins() {
        when(gardes.parPharmacie(10L)).thenReturn(Flux.empty());
        Garde g = service.demanderGarde(pharmacien(2, 10L), demain, demain.plusHours(12)).block();
        assertThat(g.getStatut()).isEqualTo(StatutGarde.EN_ATTENTE);
        verify(evenements).publier(argThat(Notifie.vers(Notifie.admins(), TypeNotification.ADMIN, null)));
    }

    @Test
    void deuxDemandesQuiSeChevauchentSontRefusees() {
        when(gardes.parPharmacie(10L)).thenReturn(Flux.just(garde(StatutGarde.EN_ATTENTE)));
        StepVerifier.create(service.demanderGarde(pharmacien(2, 10L), demain.plusHours(6), demain.plusHours(20)))
                .expectError(TransitionInterditeException.class).verify();
        verify(gardes, never()).save(any());
    }

    @Test
    void uneOfficineNonValideeNePeutPasDemander() {
        when(pharmacies.findById(10L)).thenReturn(Mono.just(pharmacie(10, StatutPharmacie.EN_ATTENTE)));
        StepVerifier.create(service.demanderGarde(pharmacien(2, 10L), demain, demain.plusHours(12)))
                .expectError(TransitionInterditeException.class).verify();
    }

    @Test
    void laValidationEstConditionnelleEtPrevientLOfficine() {
        Garde enAttente = garde(StatutGarde.EN_ATTENTE);
        when(gardes.findById(7L)).thenReturn(Mono.just(enAttente), Mono.just(garde(StatutGarde.VALIDEE)));
        when(gardes.chevauchant(eq(StatutGarde.VALIDEE), any(), any())).thenReturn(Flux.empty());
        when(gardes.changerStatut(eq(7L), eq(StatutGarde.EN_ATTENTE), eq(StatutGarde.VALIDEE), any(), eq(3L), any()))
                .thenReturn(Mono.just(true));
        var d = service.validerGarde(admin(3), 7L).block();
        assertThat(d.garde().getStatut()).isEqualTo(StatutGarde.VALIDEE);
        assertThat(d.pharmacieNom()).isEqualTo("Pharmacie 10");
        verify(evenements).publier(argThat(Notifie.vers(Notifie.officine(10), TypeNotification.COMPTE, null)));
    }

    @Test
    void siUnAutreAdminADejaDecideC409() {
        when(gardes.findById(7L)).thenReturn(Mono.just(garde(StatutGarde.EN_ATTENTE)));
        when(gardes.changerStatut(any(), any(), any(), any(), any(), any())).thenReturn(Mono.just(false));
        StepVerifier.create(service.rejeterGarde(admin(3), 7L, "Tour de garde non conforme"))
                .expectError(TransitionInterditeException.class).verify();
    }

    @Test
    void leRejetDemandeUnMotifEtSeulLAdminDecide() {
        StepVerifier.create(service.rejeterGarde(admin(3), 7L, " ")).expectError(IllegalArgumentException.class).verify();
        StepVerifier.create(service.validerGarde(pharmacien(2, 10L), 7L)).expectError(AccesRefuseException.class).verify();
        when(gardes.findById(7L)).thenReturn(Mono.just(garde(StatutGarde.REJETEE)));
        StepVerifier.create(service.validerGarde(admin(3), 7L)).expectError(TransitionInterditeException.class).verify();
    }

    @Test
    void uneSemaineInvalideNEstPasEnregistree() {
        List<PlageHoraire> chevauchement = List.of(
                PlageHoraire.de(null, 1, java.time.LocalTime.of(8, 0), java.time.LocalTime.of(14, 0)),
                PlageHoraire.de(null, 1, java.time.LocalTime.of(12, 0), java.time.LocalTime.of(20, 0)));
        StepVerifier.create(service.definirSemaine(pharmacien(2, 10L), chevauchement))
                .expectError(IllegalArgumentException.class).verify();
        verify(horaires, never()).remplacerPlages(any(), any());
    }
}
