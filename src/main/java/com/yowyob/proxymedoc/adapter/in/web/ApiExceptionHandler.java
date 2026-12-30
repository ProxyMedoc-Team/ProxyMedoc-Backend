package com.yowyob.proxymedoc.adapter.in.web;

import org.springframework.web.server.ServerWebExchange;
import com.yowyob.proxymedoc.domain.exception.RessourceMasqueeException;
import com.yowyob.proxymedoc.adapter.in.web.security.JournalAcces;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.OptimisticLockingFailureException;
import com.yowyob.proxymedoc.application.service.AuditMetier;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebInputException;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.ConflitVersionException;
import com.yowyob.proxymedoc.domain.exception.EmailNonVerifieException;
import com.yowyob.proxymedoc.domain.exception.FichierTropVolumineuxException;
import com.yowyob.proxymedoc.domain.exception.IdentifiantsInvalidesException;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.exception.ServiceIndisponibleException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.exception.TropDeDemandesException;
import com.yowyob.proxymedoc.domain.exception.TypeFichierRefuseException;
import reactor.core.publisher.Mono;

/**
 * Réponses d'erreur normalisées pour toute l'API : {"success": false, "message": ...} (et
 * "errors": {champ: message} pour la validation), comme l'ancien backend.
 *
 * Une erreur ATTENDUE (validation, règle métier) est traduite avec son message ; une erreur
 * INATTENDUE est journalisée côté serveur mais renvoyée sans détail interne.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(ApiExceptionHandler.class);

    /** AUD-05 : absent dans un contexte de test sans base, le refus est alors seulement journalisé. */
    private final ObjectProvider<AuditMetier> audit;

    public ApiExceptionHandler(ObjectProvider<AuditMetier> audit) {
        this.audit = audit;
    }

    /**
     * Le champ {@code code} est stable et lisible par le client : il distingue par exemple un
     * conflit de version (relire puis réessayer) d'une transition interdite (abandonner).
     */
    private static Mono<ResponseEntity<Map<String, Object>>> reponse(HttpStatus status, String code, String message,
                                                                     Map<String, String> erreurs) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("success", false);
        payload.put("status", status.value());
        payload.put("code", code);
        payload.put("message", message);
        if (erreurs != null && !erreurs.isEmpty()) {
            payload.put("errors", erreurs);
        }
        payload.put("timestamp", Instant.now().toString());
        return Mono.just(ResponseEntity.status(status).body(payload));
    }

    /** Validation d'un corps JSON : on renvoie les champs fautifs, pas une trace. */
    @ExceptionHandler(WebExchangeBindException.class)
    public Mono<ResponseEntity<Map<String, Object>>> validation(WebExchangeBindException e) {
        Map<String, String> champs = new LinkedHashMap<>();
        e.getBindingResult().getFieldErrors().forEach(err -> champs.putIfAbsent(err.getField(), err.getDefaultMessage()));
        String premier = champs.isEmpty() ? "La requête est invalide." : champs.values().iterator().next();
        return reponse(HttpStatus.BAD_REQUEST, "REQUETE_INVALIDE", premier, champs);
    }

    /** Corps illisible, paramètre manquant ou de type incorrect. */
    @ExceptionHandler(ServerWebInputException.class)
    public Mono<ResponseEntity<Map<String, Object>>> entree(ServerWebInputException e) {
        return reponse(HttpStatus.BAD_REQUEST, "REQUETE_INVALIDE", e.getReason() == null ? "Requête invalide." : e.getReason(), null);
    }

    /** Seuil de demandes dépassé : 429, avec l'attente en secondes dans Retry-After. */
    @ExceptionHandler(TropDeDemandesException.class)
    public Mono<ResponseEntity<Map<String, Object>>> tropDeDemandes(TropDeDemandesException e) {
        String attente = String.valueOf(e.reessayerDansSecondes());
        return reponse(HttpStatus.TOO_MANY_REQUESTS, "TROP_DE_DEMANDES", e.getMessage(), Map.of("reessayerDansSecondes", attente))
                .map(r -> ResponseEntity.status(r.getStatusCode()).header("Retry-After", attente).body(r.getBody()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public Mono<ResponseEntity<Map<String, Object>>> argument(IllegalArgumentException e) {
        return reponse(HttpStatus.BAD_REQUEST, "REQUETE_INVALIDE", e.getMessage() == null ? "Requête invalide." : e.getMessage(), null);
    }

    /**
     * Contrainte d'unicité ou d'intégrité violée en base (ex. deux inscriptions simultanées avec le
     * même email) : conflit, sans exposer le détail SQL.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public Mono<ResponseEntity<Map<String, Object>>> integrite(DataIntegrityViolationException e) {
        LOGGER.warn("Contrainte d'intégrité violée : {}", e.getMostSpecificCause().getMessage());
        return reponse(HttpStatus.CONFLICT, "CONFLIT_DONNEES", "Cette ressource existe déjà ou est encore utilisée.", null);
    }

    /**
     * Deux requêtes ont modifié le même agrégat entre-temps (verrou optimiste) : on demande à
     * l'appelant de relire puis réessayer, au lieu de perdre silencieusement une mise à jour.
     */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    public Mono<ResponseEntity<Map<String, Object>>> verrou(OptimisticLockingFailureException e) {
        LOGGER.warn("Conflit de verrou optimiste : {}", e.getMessage());
        return reponse(HttpStatus.CONFLICT, "CONFLIT_VERSION", "La ressource a été modifiée entre-temps, relisez puis réessayez.", null);
    }

    @ExceptionHandler(IdentifiantsInvalidesException.class)
    public Mono<ResponseEntity<Map<String, Object>>> identifiants(IdentifiantsInvalidesException e) {
        return reponse(HttpStatus.UNAUTHORIZED, "IDENTIFIANTS_INVALIDES", e.getMessage(), null);
    }

    /** Le frontend reconnaît ce cas au code EMAIL_NON_VERIFIE (afficher « vérifiez votre email »). */
    @ExceptionHandler(EmailNonVerifieException.class)
    public Mono<ResponseEntity<Map<String, Object>>> emailNonVerifie(EmailNonVerifieException e) {
        return reponse(HttpStatus.FORBIDDEN, "EMAIL_NON_VERIFIE", e.getMessage(), null);
    }

    /** IDN-07 : refus journalisé sans message libre. */
    @ExceptionHandler(AccesRefuseException.class)
    public Mono<ResponseEntity<Map<String, Object>>> acces(AccesRefuseException e, ServerWebExchange exchange) {
        return JournalAcces.refus(exchange, "403", audit.getIfAvailable())
                .then(reponse(HttpStatus.FORBIDDEN, "ACCES_REFUSE", e.getMessage(), null));
    }

    /** IDN-07 : objet d'un tiers, répondu comme absent (404) mais journalisé comme un refus. */
    @ExceptionHandler(RessourceMasqueeException.class)
    public Mono<ResponseEntity<Map<String, Object>>> masquee(RessourceMasqueeException e, ServerWebExchange exchange) {
        return JournalAcces.refus(exchange, "404-tiers", audit.getIfAvailable())
                .then(reponse(HttpStatus.NOT_FOUND, "INTROUVABLE", e.getMessage(), null));
    }

    /** Ressource absente ou non visible par l'utilisateur (on ne révèle pas son existence). */
    @ExceptionHandler(IntrouvableException.class)
    public Mono<ResponseEntity<Map<String, Object>>> introuvable(IntrouvableException e) {
        return reponse(HttpStatus.NOT_FOUND, "INTROUVABLE", e.getMessage(), null);
    }

    /** Transition de statut interdite depuis l'état actuel. */
    @ExceptionHandler(TransitionInterditeException.class)
    public Mono<ResponseEntity<Map<String, Object>>> transition(TransitionInterditeException e) {
        return reponse(HttpStatus.CONFLICT, "TRANSITION_INTERDITE", e.getMessage(), null);
    }

    @ExceptionHandler(FichierTropVolumineuxException.class)
    public Mono<ResponseEntity<Map<String, Object>>> tropGros(FichierTropVolumineuxException e) {
        return reponse(HttpStatus.PAYLOAD_TOO_LARGE, "FICHIER_TROP_GROS", e.getMessage(), null);
    }

    @ExceptionHandler(TypeFichierRefuseException.class)
    public Mono<ResponseEntity<Map<String, Object>>> typeRefuse(TypeFichierRefuseException e) {
        return reponse(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "TYPE_FICHIER_REFUSE", e.getMessage(), null);
    }

    /** La version envoyée par le client n'est plus la version en base : relire puis réessayer. */
    @ExceptionHandler(ConflitVersionException.class)
    public Mono<ResponseEntity<Map<String, Object>>> versionPerimee(ConflitVersionException e) {
        return reponse(HttpStatus.CONFLICT, "CONFLIT_VERSION", e.getMessage(), null);
    }

    @ExceptionHandler(ServiceIndisponibleException.class)
    public Mono<ResponseEntity<Map<String, Object>>> indisponible(ServiceIndisponibleException e) {
        LOGGER.warn("Service indisponible : {}", e.getMessage());
        return reponse(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_INDISPONIBLE", e.getMessage(), null);
    }

    /** Erreur d'appel au Kernel : le statut d'origine est conservé pour rester diagnosticable. */
    @ExceptionHandler(KernelApiException.class)
    public Mono<ResponseEntity<Map<String, Object>>> kernel(KernelApiException e) {
        HttpStatus status = HttpStatus.resolve(e.status()) == null ? HttpStatus.BAD_GATEWAY : HttpStatus.valueOf(e.status());
        LOGGER.warn("Appel Kernel en échec ({}) : {}", e.status(), e.getMessage());
        return reponse(status, "KERNEL", "Le service Kernel a refusé la requête.", null);
    }

    /** Erreurs HTTP standard (route inconnue, méthode non supportée...) : on garde leur code 4xx. */
    @ExceptionHandler(ResponseStatusException.class)
    public Mono<ResponseEntity<Map<String, Object>>> statut(ResponseStatusException e) {
        HttpStatus status = HttpStatus.resolve(e.getStatusCode().value());
        if (status == null || status.is5xxServerError()) {
            return inattendue(e);
        }
        return reponse(status, "HTTP_" + status.value(), e.getReason() == null ? status.getReasonPhrase() : e.getReason(), null);
    }

    /** Filet de sécurité : journalisé en détail, renvoyé sans détail. */
    @ExceptionHandler(Exception.class)
    public Mono<ResponseEntity<Map<String, Object>>> inattendue(Exception e) {
        LOGGER.error("Erreur inattendue", e);
        return reponse(HttpStatus.INTERNAL_SERVER_ERROR, "ERREUR_INTERNE", "Une erreur interne est survenue.", null);
    }
}
