package com.yowyob.proxymedoc.adapter.out.kernel;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import com.yowyob.proxymedoc.config.KernelClientProperties;
import com.yowyob.proxymedoc.domain.exception.IdentifiantsInvalidesException;
import com.yowyob.proxymedoc.domain.exception.ServiceIndisponibleException;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

/** IDN-02 : rafraîchissement et déconnexion relayés vers le Kernel (POST /api/auth/refresh, /logout). */
class KernelSessionTest {

    private final List<ClientRequest> requetes = new ArrayList<>();

    private KernelIdentiteAdapter adapter(HttpStatus statut, String corps) {
        KernelClientProperties proprietes = new KernelClientProperties("https://kernel.test", "app-1", "cle", "");
        WebClient client = WebClient.builder().baseUrl("https://kernel.test")
                .exchangeFunction(r -> {
                    requetes.add(r);
                    return Mono.just(ClientResponse.create(statut)
                            .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE).body(corps).build());
                })
                .build();
        return new KernelIdentiteAdapter(client, proprietes);
    }

    @Test
    void rafraichirRenvoieLesNouveauxJetons() {
        var kernel = adapter(HttpStatus.OK, "{\"success\":true,\"data\":{\"accessToken\":\"a2\",\"refreshToken\":\"r2\"}}");
        StepVerifier.create(kernel.rafraichir("r1"))
                .expectNextMatches(j -> j.accessToken().equals("a2") && j.refreshToken().equals("r2"))
                .verifyComplete();
        assertThat(requetes.get(0).url().getPath()).isEqualTo("/api/auth/refresh");
    }

    @Test
    void sansNouveauJetonDeRafraichissementOnGardeLAncien() {
        var kernel = adapter(HttpStatus.OK, "{\"data\":{\"accessToken\":\"a2\"}}");
        StepVerifier.create(kernel.rafraichir("r1"))
                .expectNextMatches(j -> j.refreshToken().equals("r1")).verifyComplete();
    }

    @Test
    void jetonRefuseParLeKernel_401() {
        StepVerifier.create(adapter(HttpStatus.UNAUTHORIZED, "{\"success\":false}").rafraichir("r1"))
                .expectError(IdentifiantsInvalidesException.class).verify();
    }

    @Test
    void kernelEnPanne_503() {
        StepVerifier.create(adapter(HttpStatus.BAD_GATEWAY, "{}").rafraichir("r1"))
                .expectError(ServiceIndisponibleException.class).verify();
        StepVerifier.create(adapter(HttpStatus.BAD_GATEWAY, "{}").deconnexion("a1", "r1"))
                .expectError(ServiceIndisponibleException.class).verify();
    }

    @Test
    void deconnexionRelaieLeJetonDAcces() {
        StepVerifier.create(adapter(HttpStatus.OK, "{\"success\":true}").deconnexion("a1", "r1")).verifyComplete();
        assertThat(requetes.get(0).url().getPath()).isEqualTo("/api/auth/logout");
        assertThat(requetes.get(0).headers().getFirst(HttpHeaders.AUTHORIZATION)).isEqualTo("Bearer a1");
    }

    @Test
    void deconnexionAvecJetonDejaInvalideReussit() {
        StepVerifier.create(adapter(HttpStatus.UNAUTHORIZED, "{}").deconnexion(null, "r1")).verifyComplete();
        StepVerifier.create(adapter(HttpStatus.OK, "{}").deconnexion(null, null)).verifyComplete();
        assertThat(requetes).hasSize(1);
    }
}
