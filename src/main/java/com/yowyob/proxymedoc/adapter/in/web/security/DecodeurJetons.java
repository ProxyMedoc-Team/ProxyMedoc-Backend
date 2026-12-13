package com.yowyob.proxymedoc.adapter.in.web.security;

import java.text.ParseException;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import com.nimbusds.jwt.JWTParser;
import com.yowyob.proxymedoc.adapter.out.dev.DevIdentiteAdapter;
import reactor.core.publisher.Mono;

/**
 * Valide les jetons : ceux du Kernel (RS256, clés publiques JWKS du Kernel) et, en mode
 * développement uniquement, ceux signés localement. L'émetteur non vérifié sert seulement à choisir
 * le validateur ; c'est la signature qui fait foi.
 */
public class DecodeurJetons implements ReactiveJwtDecoder {

    private final ReactiveJwtDecoder kernel;
    private final ReactiveJwtDecoder dev;

    public DecodeurJetons(ReactiveJwtDecoder kernel, ReactiveJwtDecoder dev) {
        this.kernel = kernel;
        this.dev = dev;
    }

    @Override
    public Mono<Jwt> decode(String jeton) {
        String emetteur;
        try {
            emetteur = JWTParser.parse(jeton).getJWTClaimsSet().getIssuer();
        } catch (ParseException e) {
            return Mono.error(new BadJwtException("Jeton illisible", e));
        }
        if (DevIdentiteAdapter.EMETTEUR.equals(emetteur)) {
            return dev != null ? dev.decode(jeton) : Mono.error(new BadJwtException("Jetons de développement désactivés"));
        }
        return kernel.decode(jeton);
    }
}
