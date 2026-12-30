package com.yowyob.proxymedoc.adapter.in.web;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.reactivestreams.Publisher;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.http.server.reactive.ServerHttpResponseDecorator;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import com.yowyob.proxymedoc.adapter.in.web.security.SessionUtilisateur;
import com.yowyob.proxymedoc.application.port.in.IdempotenceUseCase;
import com.yowyob.proxymedoc.application.port.in.IdempotenceUseCase.Reservation;
import com.yowyob.proxymedoc.application.port.out.IdempotencePort.ReponseMemorisee;
import com.yowyob.proxymedoc.application.service.IdempotenceService;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * AUD-04 : en-tête {@code Idempotency-Key} sur POST, PUT, PATCH et DELETE. La première requête
 * s'exécute et sa réponse est mémorisée 24 h ; la même requête rejouée (même utilisateur, même clé,
 * même méthode et même chemin) reçoit la même réponse, marquée {@code Idempotent-Replayed: true},
 * sans que l'action soit refaite.
 *
 * <p>Placé après la chaîne de sécurité (ordre 0 &gt; -100) : la clé est propre à l'utilisateur
 * connecté, deux comptes ne peuvent pas lire la réponse l'un de l'autre. Sans compte (connexion,
 * inscription), l'en-tête est ignoré.
 */
@Component
@Order(0)
public class IdempotenceFilter implements WebFilter {

    public static final String HEADER = "Idempotency-Key";
    public static final String HEADER_REJEU = "Idempotent-Replayed";
    private static final Set<HttpMethod> COMMANDES = Set.of(HttpMethod.POST, HttpMethod.PUT, HttpMethod.PATCH,
            HttpMethod.DELETE);

    private final IdempotenceUseCase idempotence;

    public IdempotenceFilter(IdempotenceUseCase idempotence) {
        this.idempotence = idempotence;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String cle = exchange.getRequest().getHeaders().getFirst(HEADER);
        if (cle == null || !COMMANDES.contains(exchange.getRequest().getMethod())) {
            return chain.filter(exchange);
        }
        if (!IdempotenceService.cleValide(cle)) {
            return erreur(exchange, 400, "IDEMPOTENCE_CLE_INVALIDE",
                    "L'en-tête Idempotency-Key doit faire 1 à 100 caractères (lettres, chiffres, _ . : -).");
        }
        return ReactiveSecurityContextHolder.getContext()
                .map(ctx -> ctx.getAuthentication() != null
                        && ctx.getAuthentication().getPrincipal() instanceof SessionUtilisateur s
                        && s.utilisateur() != null && s.utilisateur().getId() != null
                        ? Optional.of(s.utilisateur().getId()) : Optional.<Long>empty())
                .defaultIfEmpty(Optional.empty())
                .flatMap(id -> id.isEmpty() ? chain.filter(exchange) : traiter(exchange, chain, id.get(), cle));
    }

    private Mono<Void> traiter(ServerWebExchange exchange, WebFilterChain chain, long utilisateurId, String cle) {
        String methode = exchange.getRequest().getMethod().name();
        String chemin = chemin(exchange);
        return idempotence.reserver(utilisateurId, cle, methode, chemin).flatMap(r -> switch (r) {
            case Reservation.Nouvelle n -> executer(exchange, chain, utilisateurId, cle);
            case Reservation.Rejeu rejeu -> rejouer(exchange, rejeu.reponse());
            case Reservation.EnCours e -> erreur(exchange, 409, "IDEMPOTENCE_EN_COURS",
                    "Cette commande est encore en cours de traitement : réessayez dans un instant.");
            case Reservation.Conflit c -> erreur(exchange, 422, "IDEMPOTENCE_CLE_REUTILISEE",
                    "Cette clé Idempotency-Key a déjà servi pour une autre commande.");
        });
    }

    private Mono<Void> executer(ServerWebExchange exchange, WebFilterChain chain, long utilisateurId, String cle) {
        ServerHttpResponse originale = exchange.getResponse();
        AtomicReference<byte[]> corps = new AtomicReference<>();
        ServerHttpResponseDecorator capture = new ServerHttpResponseDecorator(originale) {
            @Override
            public Mono<Void> writeWith(Publisher<? extends DataBuffer> body) {
                return DataBufferUtils.join(Flux.from(body))
                        .flatMap(buffer -> {
                            byte[] octets = new byte[buffer.readableByteCount()];
                            buffer.read(octets);
                            DataBufferUtils.release(buffer);
                            corps.set(octets);
                            return super.writeWith(Mono.just(originale.bufferFactory().wrap(octets)));
                        })
                        .switchIfEmpty(Mono.defer(() -> super.writeWith(Flux.empty())));
            }

            @Override
            public Mono<Void> writeAndFlushWith(Publisher<? extends Publisher<? extends DataBuffer>> body) {
                return writeWith(Flux.from(body).concatMap(p -> p));
            }
        };
        return chain.filter(exchange.mutate().response(capture).build())
                .then(Mono.defer(() -> {
                    HttpStatusCode statut = capture.getStatusCode();
                    MediaType type = capture.getHeaders().getContentType();
                    return idempotence.terminer(utilisateurId, cle, statut == null ? 200 : statut.value(),
                            type == null ? null : type.toString(), corps.get());
                }))
                .onErrorResume(e -> idempotence.oublier(utilisateurId, cle).then(Mono.error(e)));
    }

    private static Mono<Void> rejouer(ServerWebExchange exchange, ReponseMemorisee r) {
        ServerHttpResponse reponse = exchange.getResponse();
        reponse.setStatusCode(HttpStatusCode.valueOf(r.codeHttp()));
        reponse.getHeaders().set(HEADER_REJEU, "true");
        if (r.typeContenu() != null) {
            reponse.getHeaders().setContentType(MediaType.parseMediaType(r.typeContenu()));
        }
        byte[] corps = r.corps() == null ? new byte[0] : r.corps();
        return corps.length == 0 ? reponse.setComplete() : reponse.writeWith(Mono.just(reponse.bufferFactory().wrap(corps)));
    }

    /** Chemin et paramètres : une même clé ne peut pas servir pour une autre ressource. */
    private static String chemin(ServerWebExchange exchange) {
        String chemin = exchange.getRequest().getPath().value();
        String query = exchange.getRequest().getURI().getRawQuery();
        String complet = query == null ? chemin : chemin + "?" + query;
        return complet.length() > 500 ? complet.substring(0, 500) : complet;
    }

    private static Mono<Void> erreur(ServerWebExchange exchange, int statut, String code, String message) {
        ServerHttpResponse reponse = exchange.getResponse();
        reponse.setStatusCode(HttpStatusCode.valueOf(statut));
        reponse.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        byte[] corps = ("{\"success\":false,\"status\":" + statut + ",\"code\":\"" + code + "\",\"message\":\""
                + message + "\",\"timestamp\":\"" + Instant.now() + "\"}").getBytes(StandardCharsets.UTF_8);
        return reponse.writeWith(Mono.just(reponse.bufferFactory().wrap(corps)));
    }
}
