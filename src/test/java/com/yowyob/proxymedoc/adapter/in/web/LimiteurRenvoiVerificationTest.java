package com.yowyob.proxymedoc.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import com.yowyob.proxymedoc.application.port.out.IdentiteKernelPort.Canal;
import com.yowyob.proxymedoc.domain.exception.TropDeDemandesException;

class LimiteurRenvoiVerificationTest {

    /** Horloge qu'on avance à la main. */
    static final class HorlogeReglable extends Clock {
        Instant maintenant = Instant.parse("2026-12-23T08:00:00Z");
        void avancer(Duration d) { maintenant = maintenant.plus(d); }
        @Override public ZoneId getZone() { return ZoneId.of("UTC"); }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return maintenant; }
    }

    private final HorlogeReglable horloge = new HorlogeReglable();

    private LimiteurRenvoiVerification limiteur(boolean proxy) {
        return new LimiteurRenvoiVerification(horloge, 60, 5, 10, 10, proxy);
    }

    @Test
    void imposeUnDelaiEntreDeuxEnvoisAuMemeNumeroQuelleQueSoitSonEcriture() {
        LimiteurRenvoiVerification l = limiteur(false);
        l.autoriser(Canal.TELEPHONE, "699 00 00 01", "1.1.1.1", null);
        horloge.avancer(Duration.ofSeconds(20));
        assertThatThrownBy(() -> l.autoriser(Canal.TELEPHONE, "+237699000001", "2.2.2.2", null))
                .isInstanceOfSatisfying(TropDeDemandesException.class,
                        e -> assertThat(e.reessayerDansSecondes()).isEqualTo(40));
        horloge.avancer(Duration.ofSeconds(40));
        assertThatCode(() -> l.autoriser(Canal.TELEPHONE, "00237 699000001", "2.2.2.2", null)).doesNotThrowAnyException();
    }

    @Test
    void plafonneLesEnvoisParDestinataireSurUneHeureGlissante() {
        LimiteurRenvoiVerification l = limiteur(false);
        for (int i = 0; i < 5; i++) {
            l.autoriser(Canal.EMAIL, "Patient@Exemple.cm", "ip-" + i, null);
            horloge.avancer(Duration.ofMinutes(2));
        }
        assertThatThrownBy(() -> l.autoriser(Canal.EMAIL, "patient@exemple.cm", "autre", null))
                .isInstanceOf(TropDeDemandesException.class);
        horloge.avancer(Duration.ofMinutes(50)); // le premier envoi sort de la fenêtre
        assertThatCode(() -> l.autoriser(Canal.EMAIL, "patient@exemple.cm", "autre", null)).doesNotThrowAnyException();
    }

    @Test
    void plafonneLesEnvoisParIpEtParCompte() {
        LimiteurRenvoiVerification l = limiteur(false);
        for (int i = 0; i < 10; i++) {
            l.autoriser(Canal.TELEPHONE, "69900000" + i, "1.1.1.1", null);
        }
        assertThatThrownBy(() -> l.autoriser(Canal.TELEPHONE, "699111111", "1.1.1.1", null))
                .isInstanceOf(TropDeDemandesException.class);

        for (int i = 0; i < 10; i++) {
            l.autoriser(Canal.TELEPHONE, "67700000" + i, "ip-" + i, "sub-1");
        }
        assertThatThrownBy(() -> l.autoriser(Canal.TELEPHONE, "677111111", "9.9.9.9", "sub-1"))
                .isInstanceOf(TropDeDemandesException.class);
    }

    @Test
    void unRefusNeComptePas() {
        LimiteurRenvoiVerification l = limiteur(false);
        l.autoriser(Canal.TELEPHONE, "699000001", "1.1.1.1", null);
        for (int i = 0; i < 20; i++) {
            assertThatThrownBy(() -> l.autoriser(Canal.TELEPHONE, "699000001", "1.1.1.1", null))
                    .isInstanceOf(TropDeDemandesException.class);
        }
        horloge.avancer(Duration.ofSeconds(60));
        assertThatCode(() -> l.autoriser(Canal.TELEPHONE, "699000001", "1.1.1.1", null)).doesNotThrowAnyException();
    }

    @Test
    void neCroitXForwardedForQueDerriereUnProxyDeConfiance() {
        MockServerHttpRequest requete = MockServerHttpRequest.post("/api/auth/verify/renvoyer")
                .remoteAddress(new InetSocketAddress("10.0.0.5", 4000))
                .header("X-Forwarded-For", "6.6.6.6, 41.202.1.2").build();
        assertThat(limiteur(false).ipCliente(requete)).isEqualTo("10.0.0.5");
        assertThat(limiteur(true).ipCliente(requete)).isEqualTo("41.202.1.2");
    }
}
