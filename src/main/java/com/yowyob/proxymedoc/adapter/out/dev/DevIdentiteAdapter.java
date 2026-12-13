package com.yowyob.proxymedoc.adapter.out.dev;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.yowyob.proxymedoc.application.port.out.IdentiteKernelPort;
import com.yowyob.proxymedoc.domain.exception.IdentifiantsInvalidesException;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * Remplaçant du Kernel AUTH pour le développement, tant que la clé Kernel n'est pas validée :
 * comptes stockés dans la table compte_dev (mot de passe haché BCrypt), jetons signés localement
 * (émetteur {@value #EMETTEUR}). Activé uniquement par app.dev-auth.enabled=true ; jamais en
 * production.
 */
public class DevIdentiteAdapter implements IdentiteKernelPort {

    public static final String EMETTEUR = "proxymedoc-dev";
    private static final int LONGUEUR_MIN = 8;

    private final DatabaseClient db;
    private final NimbusJwtEncoder encodeur;
    private final BCryptPasswordEncoder hachage = new BCryptPasswordEncoder();

    public DevIdentiteAdapter(DatabaseClient db, SecretKey cle) {
        this.db = db;
        this.encodeur = new NimbusJwtEncoder(new ImmutableSecret<>(cle));
    }

    @Override
    public boolean disponible() {
        return true;
    }

    @Override
    public Mono<Jetons> connexion(String email, String motDePasse) {
        String e = normaliser(email);
        return db.sql("SELECT subject, mot_de_passe_hash FROM compte_dev WHERE email = :email")
                .bind("email", e)
                .map((row, meta) -> new String[]{row.get("subject", String.class), row.get("mot_de_passe_hash", String.class)})
                .one()
                .publishOn(Schedulers.boundedElastic())
                .filter(c -> hachage.matches(motDePasse == null ? "" : motDePasse, c[1]))
                .switchIfEmpty(Mono.error(new IdentifiantsInvalidesException("Identifiants invalides")))
                .map(c -> new Jetons(jeton(c[0], e), null));
    }

    @Override
    public Mono<Jetons> inscription(NouveauCompte compte) {
        String e = normaliser(compte.email());
        if (compte.motDePasse() == null || compte.motDePasse().length() < LONGUEUR_MIN) {
            return Mono.error(new IllegalArgumentException(
                    "Le mot de passe doit contenir au moins " + LONGUEUR_MIN + " caractères"));
        }
        String subject = "dev|" + UUID.randomUUID();
        return db.sql("SELECT COUNT(*) AS n FROM compte_dev WHERE email = :email").bind("email", e)
                .map((row, meta) -> row.get("n", Long.class)).one()
                .flatMap(n -> n > 0 ? Mono.error(new IllegalArgumentException("Email déjà utilisé")) : Mono.just(n))
                .publishOn(Schedulers.boundedElastic())
                .map(n -> hachage.encode(compte.motDePasse()))
                .flatMap(hash -> db.sql("INSERT INTO compte_dev (email, subject, mot_de_passe_hash, date_creation) "
                                + "VALUES (:email, :subject, :hash, :date)")
                        .bind("email", e).bind("subject", subject).bind("hash", hash).bind("date", LocalDateTime.now())
                        .then())
                .then(Mono.fromSupplier(() -> new Jetons(jeton(subject, e), null)));
    }

    private String jeton(String subject, String email) {
        Instant maintenant = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(EMETTEUR)
                .subject(subject)
                .claim("email", email)
                .issuedAt(maintenant)
                .expiresAt(maintenant.plus(12, ChronoUnit.HOURS))
                .build();
        return encodeur.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }

    private static String normaliser(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}
