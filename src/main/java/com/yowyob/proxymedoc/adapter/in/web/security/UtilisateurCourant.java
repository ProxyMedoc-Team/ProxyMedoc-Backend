package com.yowyob.proxymedoc.adapter.in.web.security;

import java.util.Optional;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/** Accès à l'utilisateur de la requête en cours. */
@Component
public class UtilisateurCourant {

    static final String COMPTE_SUPPRIME = "Ce compte a été supprimé à la demande de son titulaire";

    /** Session de l'utilisateur authentifié ; vide pour un visiteur anonyme. */
    public Mono<SessionUtilisateur> session() {
        return ReactiveSecurityContextHolder.getContext()
                .flatMap(ctx -> ctx.getAuthentication() != null
                        && ctx.getAuthentication().getPrincipal() instanceof SessionUtilisateur s
                        ? Mono.just(s) : Mono.empty());
    }

    /** Profil de l'utilisateur, s'il est connecté et inscrit (pour les endpoints publics). */
    public Mono<Optional<Utilisateur>> optionnel() {
        return session().map(s -> Optional.ofNullable(s.utilisateur()).filter(u -> !u.estAnonymise()))
                .defaultIfEmpty(Optional.empty());
    }

    /**
     * Profil requis : 403 si l'utilisateur connecté n'a pas encore de profil ProxyMédoc, ou si son
     * compte a été anonymisé (effacement accepté, CNF-02).
     */
    public Mono<Utilisateur> requis() {
        return session()
                .flatMap(s -> Mono.justOrEmpty(s.utilisateur()))
                .flatMap(u -> u.estAnonymise()
                        ? Mono.error(new AccesRefuseException(COMPTE_SUPPRIME))
                        : Mono.just(u))
                .switchIfEmpty(Mono.error(new AccesRefuseException("Profil ProxyMédoc requis : terminez votre inscription")));
    }
}
