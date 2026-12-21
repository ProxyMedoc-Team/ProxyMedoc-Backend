package com.yowyob.proxymedoc.adapter.in.web.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import com.yowyob.proxymedoc.application.port.in.ProfilsUseCase;
import com.yowyob.proxymedoc.application.port.out.IdentiteKernelPort;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/** Le jeton du Kernel n'a pas d'email (champs réels : actor, adm, aud, exp, iat, iss, jti, mfa, sub, tid). */
class ConvertisseurJetonsTest {

    private final ProfilsUseCase profils = mock(ProfilsUseCase.class);
    private final IdentiteKernelPort comptes = mock(IdentiteKernelPort.class);
    private final ConvertisseurJetons convertisseur = new ConvertisseurJetons(profils, comptes);

    private static Jwt jetonKernel() {
        return Jwt.withTokenValue("jeton").header("alg", "RS256")
                .subject("sujet-1").claim("tid", "11111111-1111-1111-1111-111111111111").claim("actor", "a-1")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(600)).build();
    }

    @Test
    void sansProfilLEmailEstDemandeAuKernel() {
        when(profils.resoudre(any())).thenReturn(Mono.empty());
        when(comptes.emailDuCompte("jeton")).thenReturn(Mono.just("paterson@exemple.cm"));

        var resolu = convertisseur.resoudre(jetonKernel()).block();

        assertThat(resolu.utilisateur()).isNull();
        assertThat(resolu.identite().email()).isEqualTo("paterson@exemple.cm");
        assertThat(resolu.identite().subject()).isEqualTo("sujet-1");
    }

    @Test
    void avecUnProfilLeKernelNEstPasAppele() {
        Utilisateur u = new Utilisateur();
        u.setRole(Role.PATIENT);
        when(profils.resoudre(any())).thenReturn(Mono.just(u));

        var resolu = convertisseur.resoudre(jetonKernel()).block();

        assertThat(resolu.utilisateur()).isSameAs(u);
        verify(comptes, never()).emailDuCompte(any());
    }

    @Test
    void lAdministrateurConfigureEstReconnuParLEmailDuKernel() {
        Utilisateur admin = new Utilisateur();
        admin.setRole(Role.ADMIN);
        when(profils.resoudre(argThat(i -> i != null && i.email() == null))).thenReturn(Mono.empty());
        when(profils.resoudre(argThat(i -> i != null && "admin@exemple.cm".equals(i.email())))).thenReturn(Mono.just(admin));
        when(comptes.emailDuCompte("jeton")).thenReturn(Mono.just("admin@exemple.cm"));

        assertThat(convertisseur.resoudre(jetonKernel()).block().utilisateur()).isSameAs(admin);
    }

    @Test
    void siLeKernelNeDonneRienLIdentiteResteSansEmail() {
        when(profils.resoudre(any())).thenReturn(Mono.empty());
        when(comptes.emailDuCompte("jeton")).thenReturn(Mono.empty());

        var resolu = convertisseur.resoudre(jetonKernel()).block();

        assertThat(resolu.identite().email()).isNull();
        assertThat(resolu.utilisateur()).isNull();
    }
}
