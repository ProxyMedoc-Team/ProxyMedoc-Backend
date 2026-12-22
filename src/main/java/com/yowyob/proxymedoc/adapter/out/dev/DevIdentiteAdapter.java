package com.yowyob.proxymedoc.adapter.out.dev;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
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
    private static final Duration DUREE_RAFRAICHISSEMENT = Duration.ofDays(30);

    /** Session ouverte par un jeton de rafraîchissement. */
    private record Session(String subject, String email, Instant expiration) {
    }

    /**
     * Jetons de rafraîchissement opaques (jamais des JWT : ils ne peuvent pas servir de jeton
     * d'accès), gardés en mémoire : un redémarrage du backend de développement oblige à se reconnecter.
     */
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final SecureRandom aleatoire = new SecureRandom();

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
                .map(c -> jetons(c[0], e));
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
                .then(Mono.fromSupplier(() -> jetons(subject, e)));
    }

    /** Le jeton présenté est consommé : chaque rafraîchissement en délivre un nouveau (rotation). */
    @Override
    public Mono<Jetons> rafraichir(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            return Mono.error(new IllegalArgumentException("Le jeton de rafraîchissement est requis"));
        }
        Session s = sessions.remove(refreshToken);
        if (s == null || s.expiration().isBefore(Instant.now())) {
            return Mono.error(new IdentifiantsInvalidesException("Session expirée : reconnectez-vous"));
        }
        return Mono.just(jetons(s.subject(), s.email()));
    }

    @Override
    public Mono<Void> deconnexion(String accessToken, String refreshToken) {
        if (refreshToken != null) {
            sessions.remove(refreshToken);
        }
        return Mono.empty();
    }

    private Jetons jetons(String subject, String email) {
        sessions.values().removeIf(s -> s.expiration().isBefore(Instant.now()));
        byte[] octets = new byte[32];
        aleatoire.nextBytes(octets);
        String rafraichissement = Base64.getUrlEncoder().withoutPadding().encodeToString(octets);
        sessions.put(rafraichissement, new Session(subject, email, Instant.now().plus(DUREE_RAFRAICHISSEMENT)));
        return new Jetons(jeton(subject, email), rafraichissement);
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

    // ------------------------------------------------------------------ IDN-01 : vérification

    private final Verifications verifications = new Verifications();

    /** Ni email ni SMS en développement : le jeton ou le code est renvoyé dans {@code codeDev}. */
    @Override
    public Mono<Verification> envoyerVerification(Canal canal, String destinataire, String accessToken) {
        if (destinataire == null || destinataire.isBlank()) {
            return Mono.error(new IllegalArgumentException(canal == Canal.EMAIL ? "L'email est requis" : "Le téléphone est requis"));
        }
        return Mono.just(verifications.ouvrir(canal));
    }

    @Override
    public Mono<Void> confirmerVerification(Canal canal, String preuve, String code, String accessToken) {
        return verifications.confirmer(canal, preuve, code)
                ? Mono.empty()
                : Mono.error(new IllegalArgumentException("Vérification refusée : code ou lien invalide ou expiré"));
    }

    /** Défis en mémoire : 10 minutes, 5 essais par code, usage unique. */
    static final class Verifications {

        private static final Duration DUREE = Duration.ofMinutes(10);
        private static final int ESSAIS_MAX = 5;

        private record Defi(Canal canal, String code, Instant expiration, int essais) {
        }

        private final Map<String, Defi> defis = new ConcurrentHashMap<>();
        private final SecureRandom aleatoire = new SecureRandom();

        Verification ouvrir(Canal canal) {
            defis.values().removeIf(d -> d.expiration().isBefore(Instant.now()));
            byte[] octets = new byte[24];
            aleatoire.nextBytes(octets);
            String jeton = Base64.getUrlEncoder().withoutPadding().encodeToString(octets);
            String code = canal == Canal.EMAIL ? jeton : String.format("%06d", aleatoire.nextInt(1_000_000));
            defis.put(jeton, new Defi(canal, code, Instant.now().plus(DUREE), 0));
            return canal == Canal.EMAIL
                    ? new Verification(canal, null, (int) DUREE.toSeconds(), jeton)
                    : new Verification(canal, jeton, (int) DUREE.toSeconds(), code);
        }

        boolean confirmer(Canal canal, String preuve, String code) {
            if (preuve == null) {
                return false;
            }
            Defi d = defis.get(preuve);
            if (d == null || d.canal() != canal || d.expiration().isBefore(Instant.now())) {
                return false;
            }
            String attendu = canal == Canal.EMAIL ? preuve : code;
            if (d.code().equals(attendu)) {
                defis.remove(preuve);
                return true;
            }
            if (d.essais() + 1 >= ESSAIS_MAX) {
                defis.remove(preuve);
            } else {
                defis.put(preuve, new Defi(d.canal(), d.code(), d.expiration(), d.essais() + 1));
            }
            return false;
        }
    }
}
