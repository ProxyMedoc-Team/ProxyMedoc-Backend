package com.yowyob.proxymedoc.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;
import com.yowyob.proxymedoc.application.port.out.MembreOfficineRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Fixtures;
import com.yowyob.proxymedoc.domain.model.MembreOfficine;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.RoleOfficine;
import com.yowyob.proxymedoc.domain.model.StatutMembre;
import com.yowyob.proxymedoc.domain.model.Utilisateur;

/** IDN-08 : le contexte choisi est appliqué à chaque requête, et retombe s'il n'est plus valide. */
class ResolutionContexteTest {

    private final MembreOfficineRepositoryPort membres = mock(MembreOfficineRepositoryPort.class);
    private final ResolutionContexte resolution = new ResolutionContexte(membres);

    private static MembreOfficine actif(long pharmacieId, RoleOfficine role) {
        MembreOfficine m = MembreOfficine.inviter(pharmacieId, "x@test.cm", role, 2L, LocalDateTime.now());
        m.setStatut(StatutMembre.ACTIF);
        return m;
    }

    @Test
    void sansContexteLeProfilEstInchange() {
        Utilisateur p = Fixtures.patient(5);
        assertThat(resolution.appliquer(p).block()).isSameAs(p);
        verify(membres, never()).actif(any(), any());
    }

    @Test
    void unMembreActifAgitDansSonOfficine() {
        Utilisateur p = Fixtures.patient(5);
        p.setContexteActif("OFFICINE:10");
        when(membres.actif(5L, 10L)).thenReturn(Mono.just(actif(10, RoleOfficine.PREPARATEUR)));
        Utilisateur vue = resolution.appliquer(p).block();
        assertThat(vue.getRole()).isEqualTo(Role.PHARMACIE);
        assertThat(vue.getPharmacieId()).isEqualTo(10L);
        assertThat(vue.roleOfficine()).isEqualTo(RoleOfficine.PREPARATEUR);
    }

    @Test
    void unMembreRetireRetombeSurSonContexteParDefaut() {
        Utilisateur p = Fixtures.patient(5);
        p.setContexteActif("OFFICINE:10");
        when(membres.actif(5L, 10L)).thenReturn(Mono.empty());
        Utilisateur vue = resolution.appliquer(p).block();
        assertThat(vue.getRole()).isEqualTo(Role.PATIENT);
        assertThat(vue.getPharmacieId()).isNull();
    }

    @Test
    void leFondateurEtLePharmacienCommePatient() {
        Utilisateur t = Fixtures.pharmacien(2, 10L);
        t.setContexteActif("OFFICINE:10");
        assertThat(resolution.appliquer(t).block()).isSameAs(t);
        verify(membres, never()).actif(any(), any());
        t.setContexteActif("PATIENT");
        Utilisateur vue = resolution.appliquer(t).block();
        assertThat(vue.estPatient()).isTrue();
        assertThat(vue.getPharmacieId()).isNull();
        assertThat(vue.roleDuCompte()).isEqualTo(Role.PHARMACIE);
    }

    @Test
    void leMedecinEtLAdminNOntQueLeurContexte() {
        Utilisateur m = Fixtures.medecin(4);
        m.setContexteActif("OFFICINE:10");
        assertThat(resolution.appliquer(m).block()).isSameAs(m);
        Utilisateur a = Fixtures.admin(3);
        a.setContexteActif("PATIENT");
        assertThat(resolution.appliquer(a).block()).isSameAs(a);
        verify(membres, never()).actif(any(), any());
    }
}
