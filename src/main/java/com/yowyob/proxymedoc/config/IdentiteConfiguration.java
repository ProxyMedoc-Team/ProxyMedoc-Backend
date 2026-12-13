package com.yowyob.proxymedoc.config;

import java.nio.charset.StandardCharsets;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.web.reactive.function.client.WebClient;
import com.yowyob.proxymedoc.adapter.in.web.security.DecodeurJetons;
import com.yowyob.proxymedoc.adapter.out.dev.DevIdentiteAdapter;
import com.yowyob.proxymedoc.adapter.out.kernel.IdentiteIndisponibleAdapter;
import com.yowyob.proxymedoc.adapter.out.kernel.KernelIdentiteAdapter;
import com.yowyob.proxymedoc.application.port.out.IdentiteKernelPort;

/**
 * Choix de la source d'identité :
 * <ol>
 *   <li>clé Kernel configurée → Kernel AUTH (cas normal) ;</li>
 *   <li>sinon, app.dev-auth.enabled=true → comptes locaux de développement ;</li>
 *   <li>sinon → connexion indisponible (503).</li>
 * </ol>
 * Les jetons Kernel sont toujours acceptés ; les jetons de développement seulement en mode dev.
 */
@Configuration
public class IdentiteConfiguration {

    private static final Logger LOGGER = LoggerFactory.getLogger(IdentiteConfiguration.class);
    private static final int LONGUEUR_MIN_SECRET = 32;

    @Value("${app.dev-auth.enabled:false}")
    private boolean devActif;

    @Value("${app.dev-auth.secret:}")
    private String devSecret;

    private SecretKey cleDev() {
        if (devSecret == null || devSecret.getBytes(StandardCharsets.UTF_8).length < LONGUEUR_MIN_SECRET) {
            throw new IllegalStateException("app.dev-auth.secret (DEV_AUTH_SECRET) doit faire au moins "
                    + LONGUEUR_MIN_SECRET + " caractères quand le mode développement est activé");
        }
        return new SecretKeySpec(devSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    @Bean
    IdentiteKernelPort identiteKernel(KernelClientProperties kernel, WebClient kernelWebClient, DatabaseClient db) {
        if (kernel.apiKey() != null && !kernel.apiKey().isBlank()) {
            return new KernelIdentiteAdapter(kernelWebClient, kernel);
        }
        if (devActif) {
            LOGGER.warn("MODE DÉVELOPPEMENT : connexion par comptes locaux (compte_dev). À ne jamais activer en production.");
            return new DevIdentiteAdapter(db, cleDev());
        }
        LOGGER.warn("Aucune clé Kernel : la connexion par mot de passe est indisponible.");
        return new IdentiteIndisponibleAdapter();
    }

    @Bean
    ReactiveJwtDecoder decodeurJetons(@Value("${app.security.kernel-jwks-uri}") String jwksUri,
                                      @Value("${app.security.kernel-issuer:kernel-core}") String emetteurKernel) {
        NimbusReactiveJwtDecoder kernel = NimbusReactiveJwtDecoder.withJwkSetUri(jwksUri).build();
        kernel.setJwtValidator(JwtValidators.createDefaultWithIssuer(emetteurKernel));
        NimbusReactiveJwtDecoder dev = null;
        if (devActif) {
            dev = NimbusReactiveJwtDecoder.withSecretKey(cleDev()).macAlgorithm(MacAlgorithm.HS256).build();
            dev.setJwtValidator(JwtValidators.createDefaultWithIssuer(DevIdentiteAdapter.EMETTEUR));
        }
        return new DecodeurJetons(kernel, dev);
    }
}
