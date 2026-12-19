package com.yowyob.proxymedoc.adapter.out.kernel;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import com.yowyob.proxymedoc.domain.exception.EmailNonVerifieException;
import com.yowyob.proxymedoc.domain.exception.IdentifiantsInvalidesException;
import com.yowyob.proxymedoc.domain.exception.ServiceIndisponibleException;

/** Traduction des refus de connexion du Kernel (réponses réelles du Kernel de développement). */
class KernelErreurConnexionTest {

    private static WebClientResponseException reponse(int statut, String corps) {
        return WebClientResponseException.create(statut, "x", HttpHeaders.EMPTY,
                corps.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
    }

    @Test
    void unEmailNonVerifieNEstPasUnMauvaisMotDePasse() {
        var e = KernelIdentiteAdapter.erreurConnexion(reponse(403,
                "{\"success\":false,\"message\":\"Email address is not verified.\",\"errorCode\":\"EMAIL_NOT_VERIFIED\"}"));
        assertThat(e).isInstanceOf(EmailNonVerifieException.class).hasMessageContaining("vérifiée");
    }

    @Test
    void desIdentifiantsRefusesRestentInvalides() {
        var e = KernelIdentiteAdapter.erreurConnexion(reponse(401,
                "{\"success\":false,\"message\":\"Invalid login credentials.\",\"errorCode\":\"AUTH_INVALID_CREDENTIALS\"}"));
        assertThat(e).isInstanceOf(IdentifiantsInvalidesException.class);
    }

    @Test
    void uneErreurServeurDuKernelEstUneIndisponibilite() {
        assertThat(KernelIdentiteAdapter.erreurConnexion(reponse(502, "")))
                .isInstanceOf(ServiceIndisponibleException.class);
    }
}
