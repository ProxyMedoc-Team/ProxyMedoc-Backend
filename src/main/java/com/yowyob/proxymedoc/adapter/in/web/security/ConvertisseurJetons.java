package com.yowyob.proxymedoc.adapter.in.web.security;

import java.util.List;
import java.util.Optional;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.in.ProfilsUseCase;
import com.yowyob.proxymedoc.application.port.in.ProfilsUseCase.Identite;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/** Jeton vérifié → session : on rattache le compte Kernel à son profil ProxyMédoc et à son rôle. */
@Component
public class ConvertisseurJetons implements Converter<Jwt, Mono<AbstractAuthenticationToken>> {

    private final ProfilsUseCase profils;

    public ConvertisseurJetons(ProfilsUseCase profils) {
        this.profils = profils;
    }

    public static Identite identite(Jwt jwt) {
        String email = jwt.getClaimAsString("email");
        if (email == null || email.isBlank()) {
            email = jwt.getClaimAsString("preferredUsername");
        }
        return new Identite(jwt.getSubject(), email);
    }

    @Override
    public Mono<AbstractAuthenticationToken> convert(Jwt jwt) {
        Identite identite = identite(jwt);
        return profils.resoudre(identite)
                .map(Optional::of)
                .defaultIfEmpty(Optional.empty())
                .map(profil -> {
                    Utilisateur u = profil.orElse(null);
                    SessionUtilisateur session = new SessionUtilisateur(identite.subject(), identite.email(), u, jwt.getTokenValue());
                    return new JetonAuthentifie(session, u == null || u.getRole() == null
                            ? List.of()
                            : List.of(new SimpleGrantedAuthority("ROLE_" + u.getRole().name())));
                });
    }
}
