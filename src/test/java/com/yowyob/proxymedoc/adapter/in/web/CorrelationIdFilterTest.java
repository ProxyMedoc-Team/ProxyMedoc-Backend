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
}
