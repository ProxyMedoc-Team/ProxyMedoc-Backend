package com.yowyob.proxymedoc.adapter.in.web.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.web.server.ServerWebExchange;
import com.yowyob.proxymedoc.application.context.CorrelationId;
import reactor.core.publisher.Mono;

/**
 * IDN-07 : journal des refus d'accès (logger « proxymedoc.acces »). Seuls l'acteur, la méthode,
 * la nature du refus et le correlationId sont consignés.
 */
public final class JournalAcces {

    private static final Logger JOURNAL = LoggerFactory.getLogger("proxymedoc.acces");

    private JournalAcces() {
    }

    /** Journalise un refus sans chemin ni message libre susceptibles de contenir des données personnelles. */
    public static Mono<Void> refus(ServerWebExchange exchange, String nature) {
        String methode = exchange == null ? "?" : exchange.getRequest().getMethod().name();
        return Mono.deferContextual(context -> {
            String correlation = context.getOrDefault(CorrelationId.CONTEXT_KEY, "?");
            return ReactiveSecurityContextHolder.getContext()
                    .map(ctx -> ctx.getAuthentication() != null
                            && ctx.getAuthentication().getPrincipal() instanceof SessionUtilisateur s
                                    ? acteur(s) : "anonyme")
                    .defaultIfEmpty("anonyme")
                    .doOnNext(acteur -> JOURNAL.warn(
                            "Refus d'accès [{}] acteur={} methode={} correlationId={}",
                            nature, acteur, methode, correlation))
                    .then();
        });
    }

    private static String acteur(SessionUtilisateur s) {
        return s.utilisateur() == null ? "sans-profil" : "#" + s.utilisateur().getId() + "/" + s.utilisateur().getRole();
    }
}
