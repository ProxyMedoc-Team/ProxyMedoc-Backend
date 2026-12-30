package com.yowyob.proxymedoc.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import com.yowyob.proxymedoc.adapter.in.web.security.ConvertisseurJetons;
import com.yowyob.proxymedoc.adapter.in.web.security.JetonAuthentifie;
import com.yowyob.proxymedoc.adapter.in.web.security.SessionUtilisateur;
import com.yowyob.proxymedoc.application.port.in.IdempotenceUseCase;
import com.yowyob.proxymedoc.application.port.in.IdempotenceUseCase.Reservation;
import com.yowyob.proxymedoc.application.port.out.IdempotencePort.ReponseMemorisee;
import com.yowyob.proxymedoc.domain.model.Fixtures;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class IdempotenceFilterTest {

    private IdempotenceUseCase idempotence;
    private IdempotenceFilter filtre;
    private final AtomicInteger executions = new AtomicInteger();

    /** Contrôleur simulé : chaque exécution crée une ressource (201) et renvoie un corps JSON. */
    private final WebFilterChain controleur = ex -> {
        int n = executions.incrementAndGet();
        ex.getResponse().setStatusCode(HttpStatus.CREATED);
        ex.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        return ex.getResponse().writeWith(Mono.just(ex.getResponse().bufferFactory()
                .wrap(("{\"id\":" + n + "}").getBytes(StandardCharsets.UTF_8))));
    };

    @BeforeEach
    void setUp() {
        idempotence = mock(IdempotenceUseCase.class);
        when(idempotence.terminer(anyLong(), anyString(), anyInt(), any(), any())).thenReturn(Mono.empty());
        when(idempotence.oublier(anyLong(), anyString())).thenReturn(Mono.empty());
        filtre = new IdempotenceFilter(idempotence);
    }

    private static MockServerWebExchange requete(String cle) {
        MockServerHttpRequest.BaseBuilder<?> r = MockServerHttpRequest.post("/api/reservations?x=1");
        if (cle != null) {
            r.header(IdempotenceFilter.HEADER, cle);
        }
        return MockServerWebExchange.from(r);
    }

    private Mono<Void> connecte(ServerWebExchange exchange) {
        var u = Fixtures.patient(18);
        var auth = new JetonAuthentifie(new SessionUtilisateur("s", "p@test.cm", u, "jeton"), ConvertisseurJetons.autorites(u));
        return filtre.filter(exchange, controleur).contextWrite(ReactiveSecurityContextHolder.withAuthentication(auth));
    }

    @Test
    void laPremiereCommandeSExecuteEtSaReponseEstMemorisee() {
        when(idempotence.reserver(18L, "k1", "POST", "/api/reservations?x=1")).thenReturn(Mono.just(new Reservation.Nouvelle()));
        var exchange = requete("k1");
        StepVerifier.create(connecte(exchange)).verifyComplete();

        assertThat(executions.get()).isEqualTo(1);
        assertThat(exchange.getResponse().getBodyAsString().block()).isEqualTo("{\"id\":1}");
        verify(idempotence).terminer(eq(18L), eq("k1"), eq(201), eq("application/json"),
                eq("{\"id\":1}".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void uneCommandeRejoueeRecoitLaMemeReponseSansNouvelleExecution() {
        byte[] corps = "{\"id\":1}".getBytes(StandardCharsets.UTF_8);
        when(idempotence.reserver(18L, "k1", "POST", "/api/reservations?x=1"))
                .thenReturn(Mono.just(new Reservation.Rejeu(new ReponseMemorisee("POST", "/api/reservations?x=1", false,
                        201, "application/json", corps))));
        var exchange = requete("k1");
        StepVerifier.create(connecte(exchange)).verifyComplete();

        assertThat(executions.get()).isZero();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(exchange.getResponse().getHeaders().getFirst(IdempotenceFilter.HEADER_REJEU)).isEqualTo("true");
        assertThat(exchange.getResponse().getBodyAsString().block()).isEqualTo("{\"id\":1}");
    }

    @Test
    void enCoursEtConflitSontSignales() {
        when(idempotence.reserver(18L, "k1", "POST", "/api/reservations?x=1")).thenReturn(Mono.just(new Reservation.EnCours()));
        var enCours = requete("k1");
        StepVerifier.create(connecte(enCours)).verifyComplete();
        assertThat(enCours.getResponse().getStatusCode().value()).isEqualTo(409);

        when(idempotence.reserver(18L, "k1", "POST", "/api/reservations?x=1")).thenReturn(Mono.just(new Reservation.Conflit()));
        var conflit = requete("k1");
        StepVerifier.create(connecte(conflit)).verifyComplete();
        assertThat(conflit.getResponse().getStatusCode().value()).isEqualTo(422);
        assertThat(conflit.getResponse().getBodyAsString().block()).contains("IDEMPOTENCE_CLE_REUTILISEE");
        assertThat(executions.get()).isZero();
    }

    @Test
    void sansCleSansCompteOuPourUneLectureLeFiltreNeFaitRien() {
        StepVerifier.create(connecte(requete(null))).verifyComplete();
        StepVerifier.create(filtre.filter(requete("k1"), controleur)).verifyComplete();
        StepVerifier.create(filtre.filter(MockServerWebExchange.from(MockServerHttpRequest.get("/api/x")
                .header(IdempotenceFilter.HEADER, "k1")), controleur)).verifyComplete();
        assertThat(executions.get()).isEqualTo(3);
        verify(idempotence, never()).reserver(anyLong(), anyString(), anyString(), anyString());
    }

    @Test
    void uneCleMalFormeeEstRefusee() {
        var exchange = requete("clé avec espaces");
        StepVerifier.create(connecte(exchange)).verifyComplete();
        assertThat(exchange.getResponse().getStatusCode().value()).isEqualTo(400);
        assertThat(executions.get()).isZero();
    }

    @Test
    void uneErreurDuTraitementLibereLaCle() {
        when(idempotence.reserver(18L, "k1", "POST", "/api/reservations?x=1")).thenReturn(Mono.just(new Reservation.Nouvelle()));
        WebFilterChain enPanne = ex -> Mono.error(new IllegalStateException("panne"));
        var u = Fixtures.patient(18);
        var auth = new JetonAuthentifie(new SessionUtilisateur("s", "p@test.cm", u, "jeton"), ConvertisseurJetons.autorites(u));
        StepVerifier.create(filtre.filter(requete("k1"), enPanne).contextWrite(ReactiveSecurityContextHolder.withAuthentication(auth)))
                .expectError(IllegalStateException.class).verify();
        verify(idempotence).oublier(18L, "k1");
    }
}
