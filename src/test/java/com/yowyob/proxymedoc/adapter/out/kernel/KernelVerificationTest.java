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
import com.yowyob.proxymedoc.application.port.out.IdentiteKernelPort.Canal;
import com.yowyob.proxymedoc.config.KernelClientProperties;
import com.yowyob.proxymedoc.domain.exception.ServiceIndisponibleException;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

/** IDN-01 : vérification du contact relayée vers le Kernel (email par lien, téléphone par OTP). */
class KernelVerificationTest {

    private final List<ClientRequest> requetes = new ArrayList<>();

    private KernelIdentiteAdapter adapter(HttpStatus statut, String corps) {
        WebClient client = WebClient.builder().baseUrl("https://kernel.test")
                .exchangeFunction(r -> {
                    requetes.add(r);
                    return Mono.just(ClientResponse.create(statut)
                            .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE).body(corps).build());
                })
                .build();
        return new KernelIdentiteAdapter(client, new KernelClientProperties("https://kernel.test", "app-1", "cle", ""));
    }

    @Test
    void smsRenvoieLeDefiSansJamaisLApercuDuCode() {
        var kernel = adapter(HttpStatus.OK,
                "{\"data\":{\"challengeToken\":\"defi-1\",\"codePreview\":\"123456\",\"expiresInSeconds\":300}}");
        StepVerifier.create(kernel.envoyerVerification(Canal.TELEPHONE, "+237690000001", null))
                .expectNextMatches(v -> v.defi().equals("defi-1") && v.expireDansSecondes() == 300 && v.codeDev() == null)
                .verifyComplete();
        assertThat(requetes.get(0).url().getPath()).isEqualTo("/api/auth/phone-verification/request");
    }

    @Test
    void emailRenvoieLeLienEtRelaieLeJeton() {
        StepVerifier.create(adapter(HttpStatus.OK, "{\"success\":true}").envoyerVerification(Canal.EMAIL, "a@test.cm", "acces"))
                .expectNextMatches(v -> v.canal() == Canal.EMAIL && v.defi() == null).verifyComplete();
        assertThat(requetes.get(0).url().getPath()).isEqualTo("/api/auth/email-verification/resend");
        assertThat(requetes.get(0).headers().getFirst(HttpHeaders.AUTHORIZATION)).isEqualTo("Bearer acces");
    }

    @Test
    void confirmationParCanal() {
        StepVerifier.create(adapter(HttpStatus.OK, "{\"success\":true}").confirmerVerification(Canal.TELEPHONE, "defi-1", "123456", null))
                .verifyComplete();
        StepVerifier.create(adapter(HttpStatus.OK, "{\"success\":true}").confirmerVerification(Canal.EMAIL, "lien-1", null, null))
                .verifyComplete();
        assertThat(requetes).extracting(r -> r.url().getPath())
                .containsExactly("/api/auth/phone-verification/confirm", "/api/auth/email-verification/confirm");
    }

    @Test
    void codeRefuse_400AvecLeMessageDuKernel_panne_503() {
        StepVerifier.create(adapter(HttpStatus.BAD_REQUEST, "{\"success\":false,\"message\":\"Code expiré\"}")
                        .confirmerVerification(Canal.TELEPHONE, "defi-1", "000000", null))
                .expectErrorMatches(e -> e instanceof IllegalArgumentException && e.getMessage().equals("Code expiré"))
                .verify();
        StepVerifier.create(adapter(HttpStatus.SERVICE_UNAVAILABLE, "{}").envoyerVerification(Canal.EMAIL, "a@test.cm", null))
                .expectError(ServiceIndisponibleException.class).verify();
    }

    @Test
    void champsManquants_400SansAppelerLeKernel() {
        var kernel = adapter(HttpStatus.OK, "{}");
        StepVerifier.create(kernel.envoyerVerification(Canal.TELEPHONE, " ", null)).expectError(IllegalArgumentException.class).verify();
        StepVerifier.create(kernel.confirmerVerification(Canal.TELEPHONE, "defi-1", null, null)).expectError(IllegalArgumentException.class).verify();
        assertThat(requetes).isEmpty();
    }
}
