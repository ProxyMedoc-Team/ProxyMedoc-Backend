package com.yowyob.proxymedoc.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import com.yowyob.proxymedoc.application.context.CorrelationId;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class CorrelationIdFilterTest {

    private final CorrelationIdFilter filtre = new CorrelationIdFilter();

    @Test
    void propageUnUuidEntrantValideEtLeRetourneDansLaReponse() {
        String identifiant = "AAAAAAAA-AAAA-4AAA-8AAA-AAAAAAAAAAAA";
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/test").header(CorrelationIdFilter.HEADER, identifiant));
        AtomicReference<String> contexte = new AtomicReference<>();

        StepVerifier.create(filtre.filter(exchange, e -> Mono.deferContextual(ctx -> {
            contexte.set(ctx.get(CorrelationId.CONTEXT_KEY));
            return Mono.empty();
        }))).verifyComplete();

        assertThat(contexte.get()).isEqualTo("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa");
        assertThat(exchange.getResponse().getHeaders().getFirst(CorrelationIdFilter.HEADER))
                .isEqualTo(contexte.get());
    }

    @Test
    void remplaceUnCorrelationIdInvalideParUnUuidGenere() {
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/test").header(CorrelationIdFilter.HEADER, "secret@example.cm"));

        StepVerifier.create(filtre.filter(exchange, e -> Mono.empty())).verifyComplete();

        assertThat(exchange.getResponse().getHeaders().getFirst(CorrelationIdFilter.HEADER))
                .matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    }

    @Test
    void propageLIpEtLApplicationPourLAudit() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/test")
                .remoteAddress(new java.net.InetSocketAddress("198.51.100.4", 5000))
                .header(CorrelationIdFilter.HEADER_APPLICATION, "proxymedoc-web")
                .header("X-Forwarded-For", "203.0.113.9"));
        AtomicReference<String> ip = new AtomicReference<>();
        AtomicReference<String> application = new AtomicReference<>();

        StepVerifier.create(filtre.filter(exchange, e -> Mono.deferContextual(ctx -> {
            ip.set(ctx.get(com.yowyob.proxymedoc.application.context.ContexteRequete.IP_KEY));
            application.set(ctx.get(com.yowyob.proxymedoc.application.context.ContexteRequete.APPLICATION_KEY));
            return Mono.empty();
        }))).verifyComplete();

        // Sans proxy de confiance, X-Forwarded-For est ignoré.
        assertThat(ip.get()).isEqualTo("198.51.100.4");
        assertThat(application.get()).isEqualTo("proxymedoc-web");
    }

    @Test
    void uneApplicationMalNommeeRetombeSurLaValeurParDefaut() {
        var avecProxy = new CorrelationIdFilter(true, "proxymedoc-backend");
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/test")
                .header(CorrelationIdFilter.HEADER_APPLICATION, "<b>Appli</b>")
                .header("X-Forwarded-For", "10.0.0.1, 203.0.113.9"));
        AtomicReference<String> ip = new AtomicReference<>();
        AtomicReference<String> application = new AtomicReference<>();

        StepVerifier.create(avecProxy.filter(exchange, e -> Mono.deferContextual(ctx -> {
            ip.set(ctx.get(com.yowyob.proxymedoc.application.context.ContexteRequete.IP_KEY));
            application.set(ctx.get(com.yowyob.proxymedoc.application.context.ContexteRequete.APPLICATION_KEY));
            return Mono.empty();
        }))).verifyComplete();

        assertThat(ip.get()).isEqualTo("203.0.113.9");
        assertThat(application.get()).isEqualTo("proxymedoc-backend");
    }
}
