package com.yowyob.proxymedoc.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EvenementAuditTest {

    @Test
    void lempreinteEstStableEtLieLesMetadonneesEtLaChaine() {
        EvenementAudit evenement = evenement("reservation", "RESERVATION_CREEE");
        String precedente = "0".repeat(64);

        assertThat(EmpreinteAudit.calculer(evenement, precedente))
                .isEqualTo(EmpreinteAudit.calculer(evenement, precedente))
                .hasSize(64)
                .matches("[0-9a-f]{64}");
        assertThat(EmpreinteAudit.calculer(evenement("reservation", "RESERVATION_ANNULEE"), precedente))
                .isNotEqualTo(EmpreinteAudit.calculer(evenement, precedente));
        assertThat(EmpreinteAudit.calculer(evenement, "1".repeat(64)))
                .isNotEqualTo(EmpreinteAudit.calculer(evenement, precedente));
    }

    @Test
    void laListeBlancheRefuseLesValeursQuiRessemblentAUneDonneePersonnelle() {
        assertThatThrownBy(() -> new EvenementAudit(UUID.randomUUID(), "patient@example.cm", "PATIENT",
                null, null, "RESERVATION", "rsv-1", "CREER", null, "OUVERTE",
                Instant.parse("2026-12-29T00:00:00Z"), null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new EvenementAudit(UUID.randomUUID(), "usr-1", "PATIENT",
                "OFFICINE", null, "RESERVATION", "rsv-1", "CREER", null, "OUVERTE",
                Instant.parse("2026-12-29T00:00:00Z"), null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void laDateEstRameneeALaMicrosecondeCommeEnBase() {
        EvenementAudit e = new EvenementAudit(UUID.randomUUID(), "1", "PATIENT", null, null, "RESERVATION", "2",
                "RESERVATION_CREEE", null, null, Instant.parse("2026-12-30T08:00:00.123456789Z"), null);
        assertThat(e.dateUtc()).isEqualTo(Instant.parse("2026-12-30T08:00:00.123456Z"));
    }

    @Test
    void lIpEtLApplicationSontControleesEtEntrentDansLEmpreinte() {
        EvenementAudit sans = evenement("reservation", "RESERVATION_CREEE");
        EvenementAudit avec = sans.avecContexte(null, "2001:db8::1", "proxymedoc-web");
        assertThat(avec.ip()).isEqualTo("2001:db8::1");
        assertThat(avec.application()).isEqualTo("proxymedoc-web");
        assertThat(avec.correlationId()).isEqualTo(sans.correlationId());
        assertThat(EmpreinteAudit.calculer(avec, "0".repeat(64))).isNotEqualTo(EmpreinteAudit.calculer(sans, "0".repeat(64)));

        assertThatThrownBy(() -> sans.avecContexte(null, "<script>", null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> sans.avecContexte(null, null, "Mon Appli")).isInstanceOf(IllegalArgumentException.class);
    }

    private static EvenementAudit evenement(String objetId, String action) {
        return new EvenementAudit(UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"),
                "123", "PATIENT", "OFFICINE", "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb",
                "RESERVATION", UUID.nameUUIDFromBytes(objetId.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString(),
                action, null, "OUVERTE", Instant.parse("2026-12-29T00:00:00Z"),
                "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb");
    }
}
