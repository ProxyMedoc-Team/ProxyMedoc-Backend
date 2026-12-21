package com.yowyob.proxymedoc.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import com.yowyob.proxymedoc.application.port.out.MembreOfficineRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.RessourceMasqueeException;
import com.yowyob.proxymedoc.domain.model.Fixtures;
import com.yowyob.proxymedoc.domain.model.MembreOfficine;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.RoleOfficine;
import com.yowyob.proxymedoc.domain.model.StatutMembre;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.Utilisateur;

/** IDN-08 : liste des contextes et choix du contexte actif. */
class ContexteServiceTest {

    private final UtilisateurRepositoryPort utilisateurs = mock(UtilisateurRepositoryPort.class);
    private final MembreOfficineRepositoryPort membres = mock(MembreOfficineRepositoryPort.class);
    private final PharmacieRepositoryPort pharmacies = mock(PharmacieRepositoryPort.class);
    private final ContexteService service = new ContexteService(utilisateurs, membres, pharmacies, new ResolutionContexte(membres));

    private final Utilisateur patient = Fixtures.patient(5);

    private static MembreOfficine actif(long pharmacieId) {
        MembreOfficine m = MembreOfficine.inviter(pharmacieId, "patient5@test.cm", RoleOfficine.PREPARATEUR, 2L, LocalDateTime.now());
        m.setStatut(StatutMembre.ACTIF);
        m.setUtilisateurId(5L);
        return m;
    }

    @BeforeEach
    void setUp() {
        when(utilisateurs.findById(5L)).thenReturn(Mono.just(Fixtures.patient(5)));
        when(utilisateurs.save(any())).thenAnswer(i -> Mono.just(i.getArgument(0)));
        when(membres.actif(any(), any())).thenReturn(Mono.empty());
        when(membres.actifsDe(any())).thenReturn(Flux.empty());
    }

    @Test
    void lesContextesDUnPatientMembreDUneOfficine() {
        when(membres.actifsDe(5L)).thenReturn(Flux.just(actif(10)));
        when(pharmacies.findAllById(any())).thenReturn(Flux.just(Fixtures.pharmacie(10, StatutPharmacie.VALIDEE)));
        var liste = service.contextes(patient).block();
        assertThat(liste).hasSize(2);
        assertThat(liste.get(0).role()).isEqualTo(Role.PATIENT);
        assertThat(liste.get(0).actif()).isTrue();
        assertThat(liste.get(1).pharmacieId()).isEqualTo(10L);
        assertThat(liste.get(1).roleOfficine()).isEqualTo(RoleOfficine.PREPARATEUR);
        assertThat(liste.get(1).actif()).isFalse();
    }

    @Test
    void leFondateurVoitSonOfficineCommeTitulaire() {
        Utilisateur t = Fixtures.pharmacien(2, 10L);
        when(pharmacies.findAllById(any())).thenReturn(Flux.just(Fixtures.pharmacie(10, StatutPharmacie.VALIDEE)));
        var liste = service.contextes(t).block();
        assertThat(liste).extracting(c -> c.role()).containsExactly(Role.PATIENT, Role.PHARMACIE);
        assertThat(liste.get(1).roleOfficine()).isEqualTo(RoleOfficine.TITULAIRE);
        assertThat(liste.get(1).actif()).isTrue();
    }

    @Test
    void leMedecinNAQuUnContexte() {
        assertThat(service.contextes(Fixtures.medecin(4)).block()).hasSize(1);
        StepVerifier.create(service.choisir(Fixtures.medecin(4), null)).expectError(AccesRefuseException.class).verify();
    }

    @Test
    void choisirUneOfficineDontOnEstMembreEnregistreLeCompteEtRenvoieLaVue() {
        when(membres.actif(5L, 10L)).thenReturn(Mono.just(actif(10)));
        Utilisateur vue = service.choisir(patient, 10L).block();
        assertThat(vue.getRole()).isEqualTo(Role.PHARMACIE);
        assertThat(vue.roleOfficine()).isEqualTo(RoleOfficine.PREPARATEUR);
        ArgumentCaptor<Utilisateur> saved = ArgumentCaptor.forClass(Utilisateur.class);
        verify(utilisateurs).save(saved.capture());
        assertThat(saved.getValue().getContexteActif()).isEqualTo("OFFICINE:10");
        assertThat(saved.getValue().getRole()).isEqualTo(Role.PATIENT);
    }

    @Test
    void choisirUneOfficineEtrangereEstMasque() {
        StepVerifier.create(service.choisir(patient, 99L)).expectError(RessourceMasqueeException.class).verify();
        verify(utilisateurs, never()).save(any());
    }

    @Test
    void revenirEnPatientDepuisUneVueNEnregistrePasLaVue() {
        Utilisateur vue = Fixtures.patient(5).enContexte(Role.PHARMACIE, 10L, RoleOfficine.PREPARATEUR);
        Utilisateur apres = service.choisir(vue, null).block();
        assertThat(apres.getRole()).isEqualTo(Role.PATIENT);
        ArgumentCaptor<Utilisateur> saved = ArgumentCaptor.forClass(Utilisateur.class);
        verify(utilisateurs).save(saved.capture());
        assertThat(saved.getValue().getContexteActif()).isEqualTo("PATIENT");
        assertThat(saved.getValue().getRole()).isEqualTo(Role.PATIENT);
        assertThat(saved.getValue().getPharmacieId()).isNull();
    }
}
