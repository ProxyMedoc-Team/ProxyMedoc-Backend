package com.yowyob.proxymedoc.adapter.in.web;

import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import com.yowyob.proxymedoc.application.context.ContexteRequete;
import com.yowyob.proxymedoc.application.context.CorrelationId;
import reactor.core.publisher.Mono;
import reactor.util.context.Context;

/**
 * Valide ou génère le correlationId, le renvoie, et propage dans le contexte Reactor ce dont
 * l'audit a besoin (AUD-01) : correlationId, IP du client et application cliente.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter implements WebFilter {

    public static final String HEADER = "X-Correlation-Id";
    /** En-tête facultatif par lequel un client se nomme (ex. proxymedoc-web, proxymedoc-mobile). */
    public static final String HEADER_APPLICATION = "X-Client-Application";
    public static final String APPLICATION_PAR_DEFAUT = "proxymedoc-backend";

    private static final Pattern UUID_CANONIQUE =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final Pattern APPLICATION = Pattern.compile("[a-z0-9][a-z0-9._-]{0,59}");
    private static final Pattern IP = Pattern.compile("[0-9a-fA-F.:]{2,45}");

    private final boolean proxyDeConfiance;
    private final String applicationParDefaut;

    public CorrelationIdFilter() {
        this(false, APPLICATION_PAR_DEFAUT);
    }

    @Autowired
    public CorrelationIdFilter(@Value("${app.verification.renvoi.proxy-de-confiance:false}") boolean proxyDeConfiance,
                               @Value("${app.audit.application:" + APPLICATION_PAR_DEFAUT + "}") String applicationParDefaut) {
        this.proxyDeConfiance = proxyDeConfiance;
        this.applicationParDefaut = applicationParDefaut;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String entrant = exchange.getRequest().getHeaders().getFirst(HEADER);
        String correlationId = UUID_CANONIQUE.matcher(entrant == null ? "" : entrant).matches()
                ? UUID.fromString(entrant).toString()
                : UUID.randomUUID().toString();
        exchange.getResponse().getHeaders().set(HEADER, correlationId);

        String annoncee = exchange.getRequest().getHeaders().getFirst(HEADER_APPLICATION);
        String application = annoncee != null && APPLICATION.matcher(annoncee).matches() ? annoncee : applicationParDefaut;
        String ip = IpCliente.de(exchange.getRequest(), proxyDeConfiance);
        String ipValide = ip != null && IP.matcher(ip).matches() ? ip : null;

        return chain.filter(exchange).contextWrite(context -> {
            Context suite = context.put(CorrelationId.CONTEXT_KEY, correlationId)
                    .put(ContexteRequete.APPLICATION_KEY, application);
            return ipValide == null ? suite : suite.put(ContexteRequete.IP_KEY, ipValide);
        });
    }
}
