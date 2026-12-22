package com.yowyob.proxymedoc.adapter.out.kernel;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import com.yowyob.proxymedoc.application.port.out.IdentiteKernelPort;
import com.yowyob.proxymedoc.config.KernelClientProperties;
import com.yowyob.proxymedoc.domain.exception.EmailNonVerifieException;
import com.yowyob.proxymedoc.domain.exception.IdentifiantsInvalidesException;
import com.yowyob.proxymedoc.domain.exception.ServiceIndisponibleException;
import reactor.core.publisher.Mono;

/**
 * Connexion et inscription via le Kernel AUTH (POST /api/auth/login, /api/auth/sign-up), avec la
 * clé de l'application (en-têtes X-Client-Id / X-Api-Key posés par {@code kernelWebClient}).
 *
 * <p>La forme exacte de la réponse de connexion n'est pas décrite dans l'OpenAPI du Kernel
 * (« data » générique) : on y cherche « accessToken » et, si le Kernel demande de choisir un
 * contexte (« selectionToken »), on sélectionne le premier proposé. À valider dès que la clé
 * Kernel est disponible.
 */
public class KernelIdentiteAdapter implements IdentiteKernelPort {

    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger(KernelIdentiteAdapter.class);
    private static final Duration DELAI = Duration.ofSeconds(15);
    private static final ParameterizedTypeReference<Map<String, Object>> JSON = new ParameterizedTypeReference<>() {
    };

    private final WebClient kernel;
    private final KernelClientProperties proprietes;

    public KernelIdentiteAdapter(WebClient kernelWebClient, KernelClientProperties proprietes) {
        this.kernel = kernelWebClient;
        this.proprietes = proprietes;
    }

    @Override
    public boolean disponible() {
        return true;
    }

    /** GET /api/users/me avec le jeton de l'utilisateur : la réponse porte son email ({ data: { email } }). */
    @Override
    public Mono<String> emailDuCompte(String jeton) {
        return kernel.get().uri("/api/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + jeton)
                .retrieve().bodyToMono(JSON).timeout(DELAI)
                .flatMap(r -> Mono.justOrEmpty(r.get("data") instanceof Map<?, ?> data ? data.get("email") : r.get("email")))
                .filter(String.class::isInstance).cast(String.class)
                .filter(e -> e.contains("@"))
                .onErrorResume(e -> {
                    LOGGER.warn("Email du compte introuvable auprès du Kernel : {}", e.getMessage());
                    return Mono.empty();
                });
    }

    @Override
    public Mono<Jetons> connexion(String email, String motDePasse) {
        return post("/api/auth/login", Map.of("principal", email, "password", motDePasse))
                .onErrorMap(WebClientResponseException.class, KernelIdentiteAdapter::erreurConnexion)
                .flatMap(this::jetons);
    }

    /** Un email non vérifié n'est pas un mauvais mot de passe : l'utilisateur doit le savoir. */
    static RuntimeException erreurConnexion(WebClientResponseException e) {
        if (!e.getStatusCode().is4xxClientError()) {
            return new ServiceIndisponibleException("Le service de connexion ne répond pas");
        }
        if (e.getResponseBodyAsString().contains("EMAIL_NOT_VERIFIED")) {
            return new EmailNonVerifieException("Votre adresse email n'est pas encore vérifiée : ouvrez le lien "
                    + "reçu par email, puis connectez-vous.");
        }
        return new IdentifiantsInvalidesException("Identifiants invalides");
    }

    @Override
    public Mono<Jetons> inscription(NouveauCompte compte) {
        Map<String, Object> corps = new HashMap<>();
        if (proprietes.aTenant()) {
            corps.put("tenantId", proprietes.tenantId());
        }
        corps.put("firstName", compte.prenom() == null || compte.prenom().isBlank() ? compte.nom() : compte.prenom());
        corps.put("lastName", compte.nom() == null || compte.nom().isBlank() ? compte.prenom() : compte.nom());
        corps.put("username", identifiant(compte.email()));
        corps.put("email", compte.email());
        corps.put("password", compte.motDePasse());
        if (compte.telephone() != null && !compte.telephone().isBlank()) {
            corps.put("phoneNumber", compte.telephone());
        }
        return post("/api/auth/sign-up", corps)
                .onErrorMap(WebClientResponseException.class, e -> e.getStatusCode().is4xxClientError()
                        ? new IllegalArgumentException(messageKernel(e, "Inscription refusée par le service d'identité"))
                        : new ServiceIndisponibleException("Le service d'inscription ne répond pas"))
                .then(Mono.defer(() -> connexion(compte.email(), compte.motDePasse())))
                .onErrorMap(EmailNonVerifieException.class, e -> new EmailNonVerifieException(
                        "Compte créé. Ouvrez le lien de vérification reçu par email, puis connectez-vous pour "
                                + "terminer votre inscription."));
    }

    /** POST /api/auth/refresh { refreshToken } → { data: { accessToken, refreshToken, … } }. */
    @Override
    public Mono<Jetons> rafraichir(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            return Mono.error(new IllegalArgumentException("Le jeton de rafraîchissement est requis"));
        }
        return post("/api/auth/refresh", Map.of("refreshToken", refreshToken))
                .onErrorMap(WebClientResponseException.class, e -> e.getStatusCode().is4xxClientError()
                        ? new IdentifiantsInvalidesException("Session expirée : reconnectez-vous")
                        : new ServiceIndisponibleException("Le service de connexion ne répond pas"))
                .flatMap(r -> chercher(r, "accessToken")
                        .map(a -> Mono.just(new Jetons(a, chercher(r, "refreshToken").orElse(refreshToken))))
                        .orElseGet(() -> Mono.error(new ServiceIndisponibleException("Réponse de rafraîchissement inattendue"))));
    }

    /**
     * POST /api/auth/logout { refreshToken }, avec le jeton d'accès s'il est fourni. Un jeton déjà
     * invalide (4xx) n'empêche pas la déconnexion ; seule une panne du Kernel est signalée.
     */
    @Override
    public Mono<Void> deconnexion(String accessToken, String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            return Mono.empty();
        }
        WebClient.RequestBodySpec requete = kernel.post().uri("/api/auth/logout");
        if (accessToken != null && !accessToken.isBlank()) {
            requete = requete.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
        }
        return requete.bodyValue(Map.of("refreshToken", refreshToken)).retrieve().toBodilessEntity().timeout(DELAI)
                .then()
                .onErrorResume(WebClientResponseException.class, e -> e.getStatusCode().is4xxClientError()
                        ? Mono.empty()
                        : Mono.error(new ServiceIndisponibleException("Le service de connexion ne répond pas")));
    }

    /**
     * IDN-01. Email : POST /api/auth/email-verification/resend { email } (le Kernel renvoie le lien
     * de vérification). Téléphone : POST /api/auth/phone-verification/request { channel: SMS,
     * recipient, purpose } → { data: { challengeToken, expiresInSeconds } }. L'aperçu du code que
     * le Kernel peut renvoyer en test (« codePreview ») n'est jamais transmis.
     */
    @Override
    public Mono<Verification> envoyerVerification(Canal canal, String destinataire, String accessToken) {
        if (destinataire == null || destinataire.isBlank()) {
            return Mono.error(new IllegalArgumentException(canal == Canal.EMAIL ? "L'email est requis" : "Le téléphone est requis"));
        }
        if (canal == Canal.EMAIL) {
            return post("/api/auth/email-verification/resend", Map.of("email", destinataire.trim()), accessToken)
                    .onErrorMap(WebClientResponseException.class, KernelIdentiteAdapter::erreurVerification)
                    .map(r -> new Verification(Canal.EMAIL, null, entier(r, "expiresInSeconds"), null));
        }
        return post("/api/auth/phone-verification/request",
                Map.of("channel", "SMS", "recipient", destinataire.trim(), "purpose", "PHONE_VERIFICATION"), accessToken)
                .onErrorMap(WebClientResponseException.class, KernelIdentiteAdapter::erreurVerification)
                .flatMap(r -> chercher(r, "challengeToken")
                        .map(d -> Mono.just(new Verification(Canal.TELEPHONE, d, entier(r, "expiresInSeconds"), null)))
                        .orElseGet(() -> Mono.error(new ServiceIndisponibleException("Réponse de vérification inattendue"))));
    }

    /**
     * IDN-01. Email : POST /api/auth/email-verification/confirm { verificationToken }. Téléphone :
     * POST /api/auth/phone-verification/confirm { challengeToken, code }.
     */
    @Override
    public Mono<Void> confirmerVerification(Canal canal, String preuve, String code, String accessToken) {
        if (preuve == null || preuve.isBlank() || (canal == Canal.TELEPHONE && (code == null || code.isBlank()))) {
            return Mono.error(new IllegalArgumentException(canal == Canal.EMAIL
                    ? "Le jeton du lien de vérification est requis" : "Le défi et le code reçu par SMS sont requis"));
        }
        Mono<Map<String, Object>> appel = canal == Canal.EMAIL
                ? post("/api/auth/email-verification/confirm", Map.of("verificationToken", preuve.trim()), accessToken)
                : post("/api/auth/phone-verification/confirm", Map.of("challengeToken", preuve.trim(), "code", code.trim()), accessToken);
        return appel.onErrorMap(WebClientResponseException.class, KernelIdentiteAdapter::erreurVerification).then();
    }

    /** 4xx : preuve invalide, expirée, trop de tentatives… (400, message du Kernel) ; sinon 503. */
    static RuntimeException erreurVerification(WebClientResponseException e) {
        return e.getStatusCode().is4xxClientError()
                ? new IllegalArgumentException(messageKernel(e, "Vérification refusée : code ou lien invalide ou expiré"))
                : new ServiceIndisponibleException("Le service de vérification ne répond pas");
    }

    private static Integer entier(Map<String, Object> reponse, String cle) {
        Object data = reponse.get("data");
        Object v = data instanceof Map<?, ?> d ? d.get(cle) : reponse.get(cle);
        return v instanceof Number n ? n.intValue() : null;
    }

    /**
     * Le Kernel refuse un email comme username : 3 à 32 caractères, lettres, chiffres, « . », « _ »
     * ou « - », commençant et finissant par une lettre ou un chiffre. On part de la partie locale de
     * l'email, nettoyée, suivie d'un suffixe tiré de l'email complet (deux emails de même partie
     * locale ne donnent pas le même identifiant, et le même email donne toujours le même). La
     * connexion, elle, se fait toujours avec l'email.
     */
    static String identifiant(String email) {
        String normalise = email == null ? "" : email.trim().toLowerCase(java.util.Locale.ROOT);
        int arobase = normalise.indexOf('@');
        String local = (arobase >= 0 ? normalise.substring(0, arobase) : normalise)
                .replaceAll("[^a-z0-9._-]+", ".")
                .replaceAll("[._-]{2,}", ".")
                .replaceAll("^[^a-z0-9]+|[^a-z0-9]+$", "");
        if (local.length() > 25) {
            local = local.substring(0, 25).replaceAll("[^a-z0-9]+$", "");
        }
        if (local.isEmpty()) {
            local = "user";
        }
        String suffixe = String.format("%06x", normalise.hashCode() & 0xFFFFFF);
        return local + "-" + suffixe;
    }

    private Mono<Map<String, Object>> post(String chemin, Map<String, Object> corps) {
        return post(chemin, corps, null);
    }

    /** POST avec le jeton de l'utilisateur s'il est fourni ; une réponse vide donne une map vide. */
    private Mono<Map<String, Object>> post(String chemin, Map<String, Object> corps, String accessToken) {
        WebClient.RequestBodySpec requete = kernel.post().uri(chemin);
        if (accessToken != null && !accessToken.isBlank()) {
            requete = requete.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
        }
        return requete.bodyValue(corps).retrieve().bodyToMono(JSON).timeout(DELAI)
                .defaultIfEmpty(Map.of());
    }

    /** Extrait les jetons ; sélectionne le premier contexte si le Kernel le demande. */
    private Mono<Jetons> jetons(Map<String, Object> reponse) {
        Optional<String> acces = chercher(reponse, "accessToken");
        if (acces.isPresent()) {
            return Mono.just(new Jetons(acces.get(), chercher(reponse, "refreshToken").orElse(null)));
        }
        Optional<String> selection = chercher(reponse, "selectionToken");
        Optional<String> contexte = premierContexte(reponse);
        if (selection.isPresent() && contexte.isPresent()) {
            return post("/api/auth/select-context", Map.of("selectionToken", selection.get(), "contextId", contexte.get()))
                    .flatMap(r -> chercher(r, "accessToken")
                            .map(a -> Mono.just(new Jetons(a, chercher(r, "refreshToken").orElse(null))))
                            .orElseGet(() -> Mono.error(new ServiceIndisponibleException("Réponse de connexion inattendue"))));
        }
        return Mono.error(new ServiceIndisponibleException("Réponse de connexion inattendue (MFA ou vérification requise ?)"));
    }

    private static Optional<String> chercher(Object noeud, String cle) {
        if (noeud instanceof Map<?, ?> map) {
            if (map.get(cle) instanceof String s && !s.isBlank()) {
                return Optional.of(s);
            }
            for (Object v : map.values()) {
                Optional<String> trouve = chercher(v, cle);
                if (trouve.isPresent()) return trouve;
            }
        } else if (noeud instanceof List<?> liste) {
            for (Object v : liste) {
                Optional<String> trouve = chercher(v, cle);
                if (trouve.isPresent()) return trouve;
            }
        }
        return Optional.empty();
    }

    private static Optional<String> premierContexte(Map<String, Object> reponse) {
        Object data = reponse.get("data");
        if (data instanceof Map<?, ?> d && d.get("contexts") instanceof List<?> contextes && !contextes.isEmpty()
                && contextes.get(0) instanceof Map<?, ?> premier) {
            Object id = premier.get("contextId") != null ? premier.get("contextId") : premier.get("id");
            return Optional.ofNullable(id).map(Object::toString);
        }
        return Optional.empty();
    }

    private static String messageKernel(WebClientResponseException e, String parDefaut) {
        String corps = e.getResponseBodyAsString();
        int i = corps.indexOf("\"message\":\"");
        if (i < 0) {
            return parDefaut;
        }
        int debut = i + "\"message\":\"".length();
        int fin = corps.indexOf('"', debut);
        return fin > debut ? corps.substring(debut, fin) : parDefaut;
    }
}
