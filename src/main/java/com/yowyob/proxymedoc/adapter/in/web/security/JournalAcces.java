package com.yowyob.proxymedoc.adapter.in.web.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.web.server.ServerWebExchange;
import java.util.Optional;
import java.util.UUID;
import com.yowyob.proxymedoc.application.context.CorrelationId;
import com.yowyob.proxymedoc.application.service.AuditMetier;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/**
 * IDN-07 et AUD-05 : trace des refus d'accès, dans le logger « proxymedoc.acces » et dans le
 * journal d'audit. Seuls l'acteur, la méthode, la nature du refus et le correlationId sont
 * consignés : ni chemin, ni message, qui pourraient contenir des données personnelles.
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

    /**
     * AUD-05 : journalise le refus puis l'écrit aussi dans le journal d'audit, dans sa propre
     * transaction (celle de l'action refusée a déjà été annulée). Une panne du journal n'empêche
     * pas de répondre au client : elle est seulement signalée dans les logs.
     */
    public static Mono<Void> refus(ServerWebExchange exchange, String nature, AuditMetier audit) {
        Mono<Void> trace = refus(exchange, nature);
        if (audit == null) {
            return trace;
        }
        String methode = exchange == null ? "INCONNUE" : exchange.getRequest().getMethod().name();
        return trace.then(Mono.deferContextual(context -> {
            String correlation = context.getOrDefault(CorrelationId.CONTEXT_KEY, UUID.randomUUID().toString());
            return ReactiveSecurityContextHolder.getContext()
                    .map(ctx -> ctx.getAuthentication() != null
                            && ctx.getAuthentication().getPrincipal() instanceof SessionUtilisateur s
                            && s.utilisateur() != null ? Optional.of(s.utilisateur()) : Optional.<Utilisateur>empty())
                    .defaultIfEmpty(Optional.empty())
                    .flatMap(u -> audit.enregistrerRefus(u.orElse(null), methode, nature, correlation))
                    .onErrorResume(e -> {
                        JOURNAL.error("Refus d'accès non écrit dans le journal d'audit (correlationId={}) : {}",
                                correlation, e.getMessage());
                        return Mono.empty();
                    });
        }));
    }

    private static String acteur(SessionUtilisateur s) {
        return s.utilisateur() == null ? "sans-profil" : "#" + s.utilisateur().getId() + "/" + s.utilisateur().getRole();
    }
}
