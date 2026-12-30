package com.yowyob.proxymedoc.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class SignatureLiensTest {

    private final Instant maintenant = Instant.parse("2026-12-30T10:00:00Z");
    private final SignatureLiens signature = new SignatureLiens("secret-de-test", Clock.fixed(maintenant, ZoneOffset.UTC));

    @Test
    void unJetonIntactEtNonExpireDonneLaReference() {
        String jeton = signature.signer("/uploads/ordonnances/fichiers/a.pdf", maintenant.plusSeconds(300));
        assertThat(signature.verifier(jeton)).contains("/uploads/ordonnances/fichiers/a.pdf");
    }

    @Test
    void unJetonExpireOuAltereEstRefuse() {
        String jeton = signature.signer("/uploads/ordonnances/fichiers/a.pdf", maintenant.plusSeconds(300));
        String[] parties = jeton.split("\\.");
        assertThat(signature.verifier(signature.signer("/x", maintenant.minusSeconds(1)))).isEmpty();
        // Prolonger l'échéance sans resigner.
        assertThat(signature.verifier(parties[0] + "." + (Long.parseLong(parties[1]) + 3600) + "." + parties[2])).isEmpty();
        // Autre fichier, même signature.
        String autre = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString("/uploads/habilitations/b.pdf".getBytes());
        assertThat(signature.verifier(autre + "." + parties[1] + "." + parties[2])).isEmpty();
        assertThat(signature.verifier("n'importe.quoi")).isEmpty();
        assertThat(signature.verifier(null)).isEmpty();
    }

    @Test
    void unAutreSecretNeValidePasLeJeton() {
        String jeton = signature.signer("/a", maintenant.plusSeconds(60));
        assertThat(new SignatureLiens("autre", Clock.fixed(maintenant, ZoneOffset.UTC)).verifier(jeton)).isEmpty();
    }
}
