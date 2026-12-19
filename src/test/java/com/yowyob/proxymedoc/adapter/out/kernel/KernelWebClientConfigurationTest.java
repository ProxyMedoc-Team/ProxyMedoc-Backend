package com.yowyob.proxymedoc.adapter.out.kernel;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import com.yowyob.proxymedoc.config.KernelClientProperties;
import reactor.core.publisher.Mono;

/** En-têtes envoyés au Kernel : le tenant n'est transmis que s'il est renseigné. */
class KernelWebClientConfigurationTest {

    private static ClientRequest envoyer(KernelClientProperties proprietes) {
        AtomicReference<ClientRequest> capturee = new AtomicReference<>();
        WebClient client = new KernelWebClientConfiguration().kernelWebClient(proprietes)
                .mutate()
                .exchangeFunction(requete -> {
                    capturee.set(requete);
                    return Mono.just(ClientResponse.create(HttpStatus.OK).build());
                })
                .build();
        client.get().uri("/api/test").retrieve().toBodilessEntity().block();
        return capturee.get();
    }

    @Test
    void sansTenantLEnTeteNEstPasEnvoye() {
        ClientRequest requete = envoyer(new KernelClientProperties("https://kernel.test", "app-1", "cle", ""));
        assertThat(requete.headers().getFirst("X-Client-Id")).isEqualTo("app-1");
        assertThat(requete.headers().getFirst("X-Api-Key")).isEqualTo("cle");
        assertThat(requete.headers().containsHeader("X-Tenant-Id")).isFalse();
    }

    @Test
    void tenantNullEstTraiteCommeAbsent() {
        ClientRequest requete = envoyer(new KernelClientProperties("https://kernel.test", "app-1", "cle", null));
        assertThat(requete.headers().containsHeader("X-Tenant-Id")).isFalse();
    }

    @Test
    void avecTenantLEnTeteEstEnvoye() {
        ClientRequest requete = envoyer(new KernelClientProperties("https://kernel.test", "app-1", "cle", "tenant-42"));
        assertThat(requete.headers().getFirst("X-Tenant-Id")).isEqualTo("tenant-42");
    }
}
