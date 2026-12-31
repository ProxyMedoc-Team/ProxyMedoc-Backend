package com.yowyob.proxymedoc.adapter.in.web.security;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import com.yowyob.proxymedoc.application.service.AuditMetier;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsConfigurationSource;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.security.oauth2.server.resource.web.server.authentication.ServerBearerTokenAuthenticationConverter;
import reactor.core.publisher.Mono;

/**
 * Règles d'accès. Rôles : PATIENT, PHARMACIE, ADMIN (rôle du profil ProxyMédoc rattaché au compte
 * Kernel). Les contrôles « propriétaire » (ma pharmacie, mes réservations...) sont faits dans les
 * cas d'usage, en plus de ces règles.
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfiguration {

    private static final Set<String> SANS_AUTHENTIFICATION_PAR_JETON =
            Set.of("/api/auth/login", "/api/auth/refresh", "/api/auth/logout");
    private static final ServerBearerTokenAuthenticationConverter
            LECTEUR_JETON = new ServerBearerTokenAuthenticationConverter();

    private static final String PATIENT = "PATIENT";
    private static final String PHARMACIE = "PHARMACIE";
    /** IDN-06 : rôle dans l'officine du contexte actif, ajouté à PHARMACIE (titulaire ou préparateur). */
    private static final String TITULAIRE = "TITULAIRE";
    private static final String ADMIN = "ADMIN";
    private static final String MEDECIN = "MEDECIN";

    @Bean
    SecurityWebFilterChain securite(ServerHttpSecurity http, ReactiveJwtDecoder decodeur, ConvertisseurJetons convertisseur,
                                    ObjectProvider<AuditMetier> audit) {
        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .logout(ServerHttpSecurity.LogoutSpec::disable)
                .cors(c -> {
                })
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((ex, err) -> erreur(ex, HttpStatus.UNAUTHORIZED, "Authentification requise"))
                        // IDN-07 : les refus sur le rôle (règles ci-dessous) sont journalisés eux aussi.
                        .accessDeniedHandler((ex, err) -> JournalAcces.refus(ex, "403-role", audit.getIfAvailable())
                                .then(erreur(ex, HttpStatus.FORBIDDEN, "Accès refusé"))))
                .authorizeExchange(a -> a
                        .pathMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .pathMatchers("/actuator/health/**", "/actuator/info").permitAll()
                        // Supervision (TEC-04) : temps de réponse, taux d'erreurs… pour l'admin seulement.
                        .pathMatchers("/actuator/metrics", "/actuator/metrics/**").hasRole(ADMIN)
                        // IDN-01 : un email non vérifié empêche de se connecter, la vérification est donc publique.
                        .pathMatchers(HttpMethod.POST, "/api/auth/verify", "/api/auth/verify/renvoyer").permitAll()
                        .pathMatchers("/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**", "/webjars/**").permitAll()
                        // --- Authentification (relayée vers le Kernel) ---
                        .pathMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/register",
                                "/api/auth/refresh", "/api/auth/logout").permitAll()
                        // --- Fichiers ---
                        // Ordonnances (données médicales) : jamais servies en statique, seulement via
                        // GET /api/ordonnances/{id}/fichier qui vérifie le patient / la pharmacie.
                        // TEC-03 : le jeton signé et de courte durée tient lieu d'autorisation.
                        .pathMatchers(HttpMethod.GET, "/api/fichiers/telecharger").permitAll()
                        .pathMatchers("/uploads/ordonnances/**").denyAll()
                        // Pièces des habilitations (IDN-04) : jamais en accès direct, seulement via
                        // /api/admin/habilitations/{id}/pieces/{n}.
                        .pathMatchers("/uploads/habilitations/**").denyAll()
                        // Documents légaux des pharmacies : admin uniquement.
                        .pathMatchers(HttpMethod.GET, "/uploads/pharmacies/documents/**").hasRole(ADMIN)
                        .pathMatchers(HttpMethod.GET, "/uploads/**").permitAll()
                        // --- Pharmacies ---
                        // Profil de l'officine : le préparateur le lit, seul le titulaire le modifie (IDN-06).
                        .pathMatchers(HttpMethod.PUT, "/api/pharmacies/me", "/api/pharmacies/me/**").hasRole(TITULAIRE)
                        .pathMatchers("/api/pharmacies/me", "/api/pharmacies/me/**").hasRole(PHARMACIE)
                        .pathMatchers(HttpMethod.PATCH, "/api/pharmacies/*/status").hasRole(ADMIN)
                        // PHA-01 : un patient demande l'ouverture d'une officine ; il suit ses demandes.
                        .pathMatchers(HttpMethod.POST, "/api/pharmacies").hasRole(PATIENT)
                        .pathMatchers(HttpMethod.GET, "/api/pharmacies/mes-demandes").authenticated()
                        .pathMatchers(HttpMethod.GET, "/api/pharmacies", "/api/pharmacies/**").permitAll()
                        // --- Géocodage (Cameroun) : utilisé aussi avant connexion ---
                        .pathMatchers(HttpMethod.GET, "/api/geo/**").permitAll()
                        // --- Médicaments et stocks ---
                        .pathMatchers(HttpMethod.GET, "/api/medicaments", "/api/medicaments/**").permitAll()
                        .pathMatchers(HttpMethod.PUT, "/api/medicaments/*/stock").hasRole(PHARMACIE)
                        .pathMatchers(HttpMethod.DELETE, "/api/medicaments/*/stock").hasRole(PHARMACIE)
                        .pathMatchers(HttpMethod.POST, "/api/medicaments", "/api/medicaments/with-files").hasRole(PHARMACIE)
                        .pathMatchers(HttpMethod.PUT, "/api/medicaments/*").hasAnyRole(PHARMACIE, ADMIN)
                        // --- Bloc 2 : espace officine (offres, stock, horaires, gardes) et recherche publique ---
                        // IDN-06 : personnel, horaires et gardes réservés au titulaire (lecture ouverte au préparateur).
                        .pathMatchers("/api/officine/personnel", "/api/officine/personnel/**").hasRole(TITULAIRE)
                        .pathMatchers(HttpMethod.PUT, "/api/officine/horaires").hasRole(TITULAIRE)
                        .pathMatchers(HttpMethod.POST, "/api/officine/horaires/**", "/api/officine/gardes",
                                "/api/officine/gardes/**").hasRole(TITULAIRE)
                        .pathMatchers(HttpMethod.DELETE, "/api/officine/horaires/**").hasRole(TITULAIRE)
                        // --- Bloc 7 : exports CSV de l'officine (CNF-03), titulaire seulement ---
                        .pathMatchers("/api/officine/exports/**").hasRole(TITULAIRE)
                        .pathMatchers("/api/officine", "/api/officine/**").hasRole(PHARMACIE)
                        .pathMatchers(HttpMethod.GET, "/api/recherche").permitAll()
                        // --- Parcours patient ---
                        .pathMatchers(HttpMethod.POST, "/api/reservations", "/api/reservations/multiple", "/api/ordonnances", "/api/ordonnances-papier")
                        .hasRole(PATIENT)
                        // --- Bloc 4 (P2) : réorienter (RES-06), corriger un reçu (REG-03) ---
                        .pathMatchers(HttpMethod.POST, "/api/reservations/*/reorienter").hasRole(PATIENT)
                        .pathMatchers(HttpMethod.POST, "/api/recus/*/remplacer").hasRole(TITULAIRE)
                        .pathMatchers(HttpMethod.POST, "/api/ordonnances-papier/*/verification",
                                "/api/ordonnances/*/verification", "/api/ordonnances-papier/*/transcription",
                                "/api/ordonnances/*/transcription").hasRole(TITULAIRE)
                        // --- Ordonnances numériques (bloc 3) : rôle requis, puis contrôle par objet
                        // dans le cas d'usage (auteur, patient, officine destinataire ; sinon 404).
                        .pathMatchers(HttpMethod.POST, "/api/prescriptions", "/api/prescriptions/*/emettre",
                                "/api/prescriptions/*/annuler", "/api/prescriptions/*/remplacer").hasRole(MEDECIN)
                        .pathMatchers(HttpMethod.PUT, "/api/prescriptions/*/lignes").hasRole(MEDECIN)
                        .pathMatchers(HttpMethod.DELETE, "/api/prescriptions/*").hasRole(MEDECIN)
                        .pathMatchers(HttpMethod.POST, "/api/prescriptions/*/partages",
                                "/api/prescriptions/*/partages/transferer").hasRole(PATIENT)
                        .pathMatchers(HttpMethod.DELETE, "/api/prescriptions/*/partages/actif").hasRole(PATIENT)
                        .pathMatchers(HttpMethod.GET, "/api/prescriptions", "/api/prescriptions/*")
                        .hasAnyRole(PATIENT, MEDECIN, TITULAIRE)
                        // --- Comptes (bloc 1) : profil patient, habilitations des professionnels ---
                        .pathMatchers("/api/patients/me").hasRole(PATIENT)
                        // --- Bloc 7 : export et effacement des données (CNF-01, CNF-02), signalements (SIG-01) ---
                        .pathMatchers("/api/patients/me/**").hasRole(PATIENT)
                        .pathMatchers("/api/signalements", "/api/signalements/**").hasRole(PATIENT)
                        // --- Bloc 5 : alertes « de nouveau disponible » (NOT-04) ---
                        .pathMatchers("/api/alertes", "/api/alertes/**").hasRole(PATIENT)
                        .pathMatchers(HttpMethod.POST, "/api/habilitations").hasAnyRole(MEDECIN, TITULAIRE)
                        // --- Administration ---
                        .pathMatchers("/api/admin/**").hasRole(ADMIN)
                        // Tout le reste : connecté (contrôle du propriétaire dans les cas d'usage)
                        .anyExchange().authenticated())
                .oauth2ResourceServer(o -> o
                        // Connexion, rafraîchissement, déconnexion : un jeton d'accès expiré dans
                        // l'en-tête ne doit pas les bloquer (401) ; ces routes ne l'utilisent pas pour
                        // authentifier (la déconnexion le relaie seulement au Kernel).
                        .bearerTokenConverter(ex -> SANS_AUTHENTIFICATION_PAR_JETON.contains(ex.getRequest().getPath().value())
                                ? Mono.empty() : LECTEUR_JETON.convert(ex))
                        .jwt(j -> j.jwtDecoder(decodeur).jwtAuthenticationConverter(convertisseur))
                        .authenticationEntryPoint((ex, err) -> erreur(ex, HttpStatus.UNAUTHORIZED, "Session expirée ou jeton invalide")))
                .build();
    }

    /** CORS, pour les seuls appels directs du navigateur (le frontend passe par son proxy serveur). */
    @Bean
    CorsConfigurationSource corsConfigurationSource(@Value("${app.cors.allowed-origins:http://localhost:3000}") List<String> origines) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(origines);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Correlation-Id", "Idempotency-Key",
                "X-Client-Application"));
        config.setExposedHeaders(List.of("X-Correlation-Id", "Idempotent-Replayed", "Retry-After"));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    private static Mono<Void> erreur(ServerWebExchange exchange, HttpStatus statut, String message) {
        var reponse = exchange.getResponse();
        reponse.setStatusCode(statut);
        reponse.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        String code = statut == HttpStatus.UNAUTHORIZED ? "NON_AUTHENTIFIE" : "ACCES_REFUSE";
        byte[] corps = ("{\"success\":false,\"status\":" + statut.value() + ",\"code\":\"" + code
                + "\",\"message\":\"" + message + "\"}")
                .getBytes(StandardCharsets.UTF_8);
        DataBuffer buffer = reponse.bufferFactory().wrap(corps);
        return reponse.writeWith(Mono.just(buffer));
    }
}
