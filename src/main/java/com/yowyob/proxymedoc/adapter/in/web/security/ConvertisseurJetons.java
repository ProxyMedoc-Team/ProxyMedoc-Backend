package com.yowyob.proxymedoc.adapter.in.web.security;

import java.util.List;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.in.ProfilsUseCase;
import com.yowyob.proxymedoc.application.port.in.ProfilsUseCase.Identite;
import com.yowyob.proxymedoc.application.port.out.IdentiteKernelPort;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/** Jeton vérifié → session : on rattache le compte Kernel à son profil ProxyMédoc et à son rôle. */
@Component
public class ConvertisseurJetons implements Converter<Jwt, Mono<AbstractAuthenticationToken>> {

    private final ProfilsUseCase profils;
    private final IdentiteKernelPort comptes;

    public ConvertisseurJetons(ProfilsUseCase profils, IdentiteKernelPort comptes) {
        this.profils = profils;
        this.comptes = comptes;
    }

    /** Noms possibles de l'email dans un jeton ; seule une valeur contenant « @ » est retenue. */
    private static final List<String> CHAMPS_EMAIL = List.of(
            "email", "preferredUsername", "preferred_username", "username", "principal", "mail", "upn");

    private static final Logger LOGGER = LoggerFactory.getLogger(ConvertisseurJetons.class);
    private static final AtomicBoolean DIAGNOSTIC_FAIT = new AtomicBoolean();

    public static Identite identite(Jwt jwt) {
        String email = CHAMPS_EMAIL.stream()
                .map(jwt::getClaimAsString)
                .filter(v -> v != null && v.contains("@"))
                .findFirst()
                .orElse(null);
        if (email == null && DIAGNOSTIC_FAIT.compareAndSet(false, true)) {
            // Noms des champs seulement, jamais leurs valeurs (données personnelles).
            LOGGER.warn("Aucun email trouvé dans le jeton du Kernel ; champs présents : {}",
                    new TreeSet<>(jwt.getClaims().keySet()));
        }
        return new Identite(jwt.getSubject(), email);
    }

    /**
     * Le jeton du Kernel ne porte pas d'email : on le demande au service d'identité, une seule
     * fois et seulement si nécessaire (compte sans profil : création du profil, rôle ADMIN).
     */
    public Mono<Identite> completer(Identite identite, String jeton) {
        if (identite.email() != null && !identite.email().isBlank()) {
            return Mono.just(identite);
        }
        return comptes.emailDuCompte(jeton)
                .map(email -> new Identite(identite.subject(), email))
                .defaultIfEmpty(identite);
    }

    /** Profil du compte ; s'il n'en a pas encore, on complète l'email avant de retenter (admin configuré). */
    public Mono<Resolu> resoudre(Jwt jwt) {
        Identite brute = identite(jwt);
        return profils.resoudre(brute)
                .map(u -> new Resolu(brute, u))
                .switchIfEmpty(Mono.defer(() -> completer(brute, jwt.getTokenValue())
                        .flatMap(complete -> profils.resoudre(complete)
                                .map(u -> new Resolu(complete, u))
                                .defaultIfEmpty(new Resolu(complete, null)))));
    }

    /** Identité (email complété si besoin) et profil ProxyMédoc, null s'il reste à créer. */
    public record Resolu(Identite identite, Utilisateur utilisateur) {
    }

    @Override
    public Mono<AbstractAuthenticationToken> convert(Jwt jwt) {
        return resoudre(jwt)
                .map(resolu -> {
                    Identite identite = resolu.identite();
                    Utilisateur u = resolu.utilisateur();
                    SessionUtilisateur session = new SessionUtilisateur(identite.subject(), identite.email(), u, jwt.getTokenValue());
                    return new JetonAuthentifie(session, autorites(u));
                });
    }

    /**
     * Rôle du contexte actif (IDN-08) ; dans une officine, s'y ajoute le rôle dans l'officine
     * (ROLE_TITULAIRE ou ROLE_PREPARATEUR, IDN-06) pour les routes réservées au titulaire. Un
     * compte anonymisé (CNF-02) n'en a aucun.
     */
    public static List<SimpleGrantedAuthority> autorites(Utilisateur u) {
        // CNF-02 : un compte anonymisé n'a plus aucun rôle.
        if (u == null || u.getRole() == null || u.estAnonymise()) {
            return List.of();
        }
        SimpleGrantedAuthority role = new SimpleGrantedAuthority("ROLE_" + u.getRole().name());
        return u.roleOfficine() == null
                ? List.of(role)
                : List.of(role, new SimpleGrantedAuthority("ROLE_" + u.roleOfficine().name()));
    }
}
