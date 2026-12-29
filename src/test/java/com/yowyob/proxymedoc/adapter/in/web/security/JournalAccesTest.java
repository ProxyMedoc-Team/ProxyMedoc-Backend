package com.yowyob.proxymedoc.adapter.in.web.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.yowyob.proxymedoc.domain.model.Fixtures;
import reactor.test.StepVerifier;

class JournalAccesTest {

    @Test
    void lesRefusSontTracesSansEmailJetonNiCheminLibre() {
        Logger logger = (Logger) LoggerFactory.getLogger("proxymedoc.acces");
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        String email = "confidentiel@example.cm";
        String jeton = "secret-bearer-token";
        var utilisateur = Fixtures.patient(18);
        var authentication = new JetonAuthentifie(
                new SessionUtilisateur("subject", email, utilisateur, jeton),
                ConvertisseurJetons.autorites(utilisateur));
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/ressources/" + email).header("Authorization", "Bearer " + jeton));

        try {
            StepVerifier.create(JournalAcces.refus(exchange, "403-role")
                    .contextWrite(ReactiveSecurityContextHolder.withAuthentication(authentication)))
                    .verifyComplete();
            StepVerifier.create(JournalAcces.refus(exchange, "404-tiers")
                    .contextWrite(ReactiveSecurityContextHolder.withAuthentication(authentication)))
                    .verifyComplete();
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }

        String traces = appender.list.stream().map(ILoggingEvent::getFormattedMessage)
                .reduce("", (a, b) -> a + "\n" + b);
        assertThat(traces).contains("403-role", "404-tiers", "acteur=#18/PATIENT", "methode=GET");
        assertThat(traces).doesNotContain(email, jeton, "Authorization", "/api/ressources");
    }
}
