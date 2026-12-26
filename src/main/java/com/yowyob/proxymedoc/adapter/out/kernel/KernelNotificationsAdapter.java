package com.yowyob.proxymedoc.adapter.out.kernel;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import com.yowyob.proxymedoc.adapter.in.web.KernelApiException;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.application.port.out.BoiteReceptionPort;
import com.yowyob.proxymedoc.application.port.out.EnvoiNotificationPort;
import com.yowyob.proxymedoc.config.KernelClientProperties;
import com.yowyob.proxymedoc.domain.model.NotificationRecue;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import tools.jackson.databind.JsonNode;

/**
 * Notifications par le Kernel NOTIFICATION (NOT-01, NOT-02) : source de vérité quand
 * {@code app.notifications.kernel.enabled=true}.
 *
 * <p><b>Contrat à confirmer (étape 0).</b> Les chemins viennent d'API_USAGE.md, mais les corps de
 * requête et de réponse n'ont pas pu être lus sans clé ({@code /api/kernel/openapi} répond 401).
 * Les noms de champs supposés sont regroupés ci-dessous ({@link #corpsLivraison}, {@link #lireNotification},
 * {@link #lireListe}) et la lecture accepte plusieurs variantes courantes. À vérifier avec la clé
 * avant d'activer l'interrupteur ; d'ici là, l'adaptateur local est utilisé.
 *
 * <ul>
 *   <li>dépôt : {@code POST /api/notifications/deliveries}, avec la clé de l'application et
 *       l'en-tête {@code Idempotency-Key} ;</li>
 *   <li>boîte : {@code GET /api/notifications/inbox} et {@code POST /inbox/{id}/read}, avec le
 *       jeton du lecteur (le Kernel l'identifie par son jeton).</li>
 * </ul>
 */
@Component
@ConditionalOnProperty(name = "app.notifications.kernel.enabled", havingValue = "true")
class KernelNotificationsAdapter implements EnvoiNotificationPort, BoiteReceptionPort {

    private static final Logger LOGGER = LoggerFactory.getLogger(KernelNotificationsAdapter.class);

    static final String LIVRAISONS = "/api/notifications/deliveries";
    static final String BOITE = "/api/notifications/inbox";
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    /** Comptage et « tout marquer » parcourent au plus 500 notifications non lues. */
    static final int PARCOURS_MAX = 500;
    private static final int TAILLE_PARCOURS = 100;

    private final WebClient kernel;

    KernelNotificationsAdapter(WebClient kernelWebClient, KernelClientProperties proprietes) {
        if (proprietes.apiKey() == null || proprietes.apiKey().isBlank()) {
            throw new IllegalStateException(
                    "app.notifications.kernel.enabled=true exige KERNEL_API_KEY : sans clé, laissez l'interrupteur à false");
        }
        this.kernel = kernelWebClient;
    }

    // ------------------------------------------------------------------ Dépôt (NOT-01)

    @Override
    public Mono<Void> envoyer(Utilisateur destinataire, TypeNotification type, String message, String cle) {
        if (destinataire.getKernelSubject() == null || destinataire.getKernelSubject().isBlank()) {
            LOGGER.warn("Compte n°{} sans identifiant Kernel : notification « {} » non déposée", destinataire.getId(), cle);
            return Mono.empty();
        }
        return kernel.post()
                .uri(LIVRAISONS)
                .header("Idempotency-Key", cle)
                .bodyValue(corpsLivraison(destinataire.getKernelSubject(), type, message, cle))
                .retrieve()
                .toBodilessEntity()
                .then()
                // Déjà déposée sous cette clé (rejeu) : c'est un succès.
                .onErrorResume(WebClientResponseException.Conflict.class, e -> Mono.empty())
                .transform(this::borner);
    }

    /** Corps supposé de {@code POST /deliveries} : à confirmer avec /api/kernel/openapi. */
    static Map<String, Object> corpsLivraison(String destinataire, TypeNotification type, String message, String cle) {
        Map<String, Object> corps = new LinkedHashMap<>();
        corps.put("recipientUserId", destinataire);
        corps.put("channel", "IN_APP");
        corps.put("category", type.name());
        corps.put("title", "ProxyMédoc");
        corps.put("message", message);
        corps.put("idempotencyKey", cle);
        return corps;
    }

    // ------------------------------------------------------------------ Boîte de réception (NOT-02)

    @Override
    public Mono<Page<NotificationRecue>> page(Lecteur lecteur, boolean nonLuesSeulement, Pagination pagination) {
        return lireBoite(lecteur, nonLuesSeulement, pagination.page(), pagination.taille())
                .map(liste -> new Page<>(liste.contenu(), pagination.page(), pagination.taille(), liste.total()));
    }

    @Override
    public Mono<Long> nombreNonLues(Lecteur lecteur) {
        // Total annoncé par le Kernel s'il en donne un ; sinon, comptage borné.
        return lireBoite(lecteur, true, 0, 1)
                .flatMap(premiere -> premiere.totalAnnonce()
                        ? Mono.just(premiere.total())
                        : nonLues(lecteur).filter(n -> !n.lue()).count());
    }

    @Override
    public Mono<Boolean> marquerLue(Lecteur lecteur, String id) {
        return kernel.post()
                .uri(BOITE + "/{id}/read", id)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + lecteur.jeton())
                .retrieve()
                .toBodilessEntity()
                .thenReturn(true)
                // Inconnue, ou dans la boîte d'un autre compte : même réponse (404 côté API).
                .onErrorResume(WebClientResponseException.class,
                        e -> e.getStatusCode().value() == HttpStatus.NOT_FOUND.value()
                                || e.getStatusCode().value() == HttpStatus.FORBIDDEN.value()
                                ? Mono.just(false) : Mono.error(e))
                .transform(this::borner);
    }

    @Override
    public Mono<Long> marquerToutesLues(Lecteur lecteur) {
        return nonLues(lecteur)
                .filter(n -> !n.lue())
                .concatMap(n -> marquerLue(lecteur, n.id()))
                .filter(Boolean::booleanValue)
                .count();
    }

    /** Les non lues, page après page, dans la limite de {@value #PARCOURS_MAX}. */
    private Flux<NotificationRecue> nonLues(Lecteur lecteur) {
        // Toujours la page 0 serait faux si le Kernel ne filtrait pas : on avance page par page.
        return Flux.range(0, PARCOURS_MAX / TAILLE_PARCOURS)
                .concatMap(page -> lireBoite(lecteur, true, page, TAILLE_PARCOURS))
                .takeUntil(liste -> liste.contenu().size() < TAILLE_PARCOURS)
                .concatMapIterable(Liste::contenu)
                .take(PARCOURS_MAX);
    }

    private Mono<Liste> lireBoite(Lecteur lecteur, boolean nonLuesSeulement, int page, int taille) {
        return kernel.get()
                .uri(b -> b.path(BOITE)
                        .queryParam("page", page)
                        .queryParam("size", taille)
                        .queryParam("unreadOnly", nonLuesSeulement)
                        .build())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + lecteur.jeton())
                .retrieve()
                .bodyToMono(JsonNode.class)
                .map(KernelNotificationsAdapter::lireListe)
                .map(liste -> nonLuesSeulement ? liste.sansLues() : liste)
                .transform(this::borner);
    }

    /** Page de notifications : tableau nu, ou objet paginé ({@code content}, {@code items}, {@code data}). */
    record Liste(List<NotificationRecue> contenu, long total, boolean totalAnnonce) {

        /** Si le Kernel ignore le filtre « non lues », on l'applique ici (sans corriger le total). */
        Liste sansLues() {
            return new Liste(contenu.stream().filter(n -> !n.lue()).toList(), total, totalAnnonce);
        }
    }

    static Liste lireListe(JsonNode racine) {
        JsonNode elements = racine.isArray() ? racine : premier(racine, "content", "items", "data", "deliveries");
        List<NotificationRecue> contenu = new ArrayList<>();
        if (elements.isArray()) {
            elements.values().forEach(n -> contenu.add(lireNotification(n)));
        }
        JsonNode total = premier(racine, "totalElements", "total", "totalCount", "count");
        return total.isNumber()
                ? new Liste(contenu, total.asLong(), true)
                : new Liste(contenu, contenu.size(), false);
    }

    static NotificationRecue lireNotification(JsonNode n) {
        String id = premier(n, "deliveryId", "id").asString(null);
        String message = premier(n, "message", "body", "content", "text").asString("");
        TypeNotification type = type(premier(n, "category", "type", "topic").asString(null));
        LocalDateTime date = date(premier(n, "createdAt", "sentAt", "deliveredAt", "date").asString(null));
        JsonNode lue = premier(n, "read", "isRead", "seen");
        boolean estLue = lue.isMissingNode() || lue.isNull()
                ? !premier(n, "readAt", "seenAt").isMissingNode() && !premier(n, "readAt", "seenAt").isNull()
                : lue.asBoolean(false);
        return new NotificationRecue(id, type, message, date, estLue);
    }

    private static JsonNode premier(JsonNode n, String... champs) {
        for (String champ : champs) {
            JsonNode v = n.path(champ);
            if (!v.isMissingNode() && !v.isNull()) {
                return v;
            }
        }
        return n.path(champs[0]);
    }

    private static TypeNotification type(String valeur) {
        if (valeur == null) {
            return null;
        }
        try {
            return TypeNotification.valueOf(valeur);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static LocalDateTime date(String valeur) {
        if (valeur == null) {
            return null;
        }
        try {
            return OffsetDateTime.parse(valeur).toLocalDateTime();
        } catch (DateTimeParseException e) {
            try {
                return LocalDateTime.parse(valeur);
            } catch (DateTimeParseException e2) {
                return null;
            }
        }
    }

    /** Appel borné à 10 s ; les échecs techniques deviennent des KernelApiException. */
    private <T> Mono<T> borner(Mono<T> appel) {
        return appel
                .timeout(TIMEOUT)
                .onErrorMap(WebClientResponseException.class,
                        e -> new KernelApiException(e.getStatusCode().value(),
                                "Kernel NOTIFICATION a répondu " + e.getStatusCode().value(), e))
                .onErrorMap(TimeoutException.class,
                        e -> new KernelApiException(504, "Kernel NOTIFICATION n'a pas répondu dans les "
                                + TIMEOUT.toSeconds() + " s", e));
    }
}
