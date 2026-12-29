package com.yowyob.proxymedoc.adapter.in.web;

import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import com.yowyob.proxymedoc.application.context.CorrelationId;
import reactor.core.publisher.Mono;

/** Valide ou génère le correlationId, le renvoie et le propage dans le contexte Reactor. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter implements WebFilter {

    public static final String HEADER = "X-Correlation-Id";
    private static final Pattern UUID_CANONIQUE =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String entrant = exchange.getRequest().getHeaders().getFirst(HEADER);
        String correlationId = UUID_CANONIQUE.matcher(entrant == null ? "" : entrant).matches()
                ? UUID.fromString(entrant).toString()
                : UUID.randomUUID().toString();
        exchange.getResponse().getHeaders().set(HEADER, correlationId);
        return chain.filter(exchange)
                .contextWrite(context -> context.put(CorrelationId.CONTEXT_KEY, correlationId));
    }
}
