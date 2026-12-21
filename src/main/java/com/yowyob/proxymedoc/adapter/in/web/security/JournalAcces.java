package com.yowyob.proxymedoc.adapter.in.web.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * IDN-07 : journal des refus d'accès (logger « proxymedoc.acces »). On note l'acteur (identifiant
 * du profil, rôle), la route et la raison, sans donnée personnelle (ni email, ni jeton).
 */
public final class JournalAcces {

    private static final Logger JOURNAL = LoggerFactory.getLogger("proxymedoc.acces");

    private JournalAcces() {
    }

    /** Journalise un refus pour la requête en cours. */
    public static Mono<Void> refus(ServerWebExchange exchange, String nature, String raison) {
        String route = exchange == null ? "?" : exchange.getRequest().getMethod() + " " + exchange.getRequest().getPath();
        return ReactiveSecurityContextHolder.getContext()
                .map(ctx -> ctx.getAuthentication() != null && ctx.getAuthentication().getPrincipal() instanceof SessionUtilisateur s
                        ? acteur(s) : "anonyme")
                .defaultIfEmpty("anonyme")
                .doOnNext(acteur -> JOURNAL.warn("Refus d'accès [{}] acteur={} route={} raison={}", nature, acteur, route, raison))
                .then();
    }

    private static String acteur(SessionUtilisateur s) {
        return s.utilisateur() == null ? "sans-profil" : "#" + s.utilisateur().getId() + "/" + s.utilisateur().getRole();
    }
}
