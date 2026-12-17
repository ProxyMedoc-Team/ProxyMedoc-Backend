package com.yowyob.proxymedoc.adapter.in.web;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebInputException;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.IdentifiantsInvalidesException;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.exception.ServiceIndisponibleException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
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

    private static Mono<ResponseEntity<Map<String, Object>>> reponse(HttpStatus status, String message,
                                                                     Map<String, String> erreurs) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("success", false);
        payload.put("status", status.value());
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
        return reponse(HttpStatus.BAD_REQUEST, premier, champs);
    }

    /** Corps illisible, paramètre manquant ou de type incorrect. */
    @ExceptionHandler(ServerWebInputException.class)
    public Mono<ResponseEntity<Map<String, Object>>> entree(ServerWebInputException e) {
        return reponse(HttpStatus.BAD_REQUEST, e.getReason() == null ? "Requête invalide." : e.getReason(), null);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public Mono<ResponseEntity<Map<String, Object>>> argument(IllegalArgumentException e) {
        return reponse(HttpStatus.BAD_REQUEST, e.getMessage() == null ? "Requête invalide." : e.getMessage(), null);
    }

    /**
     * Contrainte d'unicité ou d'intégrité violée en base (ex. deux inscriptions simultanées avec le
     * même email) : conflit, sans exposer le détail SQL.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public Mono<ResponseEntity<Map<String, Object>>> integrite(DataIntegrityViolationException e) {
        LOGGER.warn("Contrainte d'intégrité violée : {}", e.getMostSpecificCause().getMessage());
        return reponse(HttpStatus.CONFLICT, "Cette ressource existe déjà ou est encore utilisée.", null);
    }

    /**
     * Deux requêtes ont modifié le même agrégat entre-temps (verrou optimiste) : on demande à
     * l'appelant de relire puis réessayer, au lieu de perdre silencieusement une mise à jour.
     */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    public Mono<ResponseEntity<Map<String, Object>>> verrou(OptimisticLockingFailureException e) {
        LOGGER.warn("Conflit de verrou optimiste : {}", e.getMessage());
        return reponse(HttpStatus.CONFLICT, "La ressource a été modifiée entre-temps, relisez puis réessayez.", null);
    }

    @ExceptionHandler(IdentifiantsInvalidesException.class)
    public Mono<ResponseEntity<Map<String, Object>>> identifiants(IdentifiantsInvalidesException e) {
        return reponse(HttpStatus.UNAUTHORIZED, e.getMessage(), null);
    }

    @ExceptionHandler(AccesRefuseException.class)
    public Mono<ResponseEntity<Map<String, Object>>> acces(AccesRefuseException e) {
        return reponse(HttpStatus.FORBIDDEN, e.getMessage(), null);
    }

    /** Ressource absente ou non visible par l'utilisateur (on ne révèle pas son existence). */
    @ExceptionHandler(IntrouvableException.class)
    public Mono<ResponseEntity<Map<String, Object>>> introuvable(IntrouvableException e) {
        return reponse(HttpStatus.NOT_FOUND, e.getMessage(), null);
    }

    /** Transition de statut interdite depuis l'état actuel. */
    @ExceptionHandler(TransitionInterditeException.class)
    public Mono<ResponseEntity<Map<String, Object>>> transition(TransitionInterditeException e) {
        return reponse(HttpStatus.CONFLICT, e.getMessage(), null);
    }

    @ExceptionHandler(Multipart.FichierTropVolumineuxException.class)
    public Mono<ResponseEntity<Map<String, Object>>> tropGros(Multipart.FichierTropVolumineuxException e) {
        return reponse(HttpStatus.PAYLOAD_TOO_LARGE, e.getMessage(), null);
    }

    @ExceptionHandler(ServiceIndisponibleException.class)
    public Mono<ResponseEntity<Map<String, Object>>> indisponible(ServiceIndisponibleException e) {
        LOGGER.warn("Service indisponible : {}", e.getMessage());
        return reponse(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage(), null);
    }

    /** Erreur d'appel au Kernel : le statut d'origine est conservé pour rester diagnosticable. */
    @ExceptionHandler(KernelApiException.class)
    public Mono<ResponseEntity<Map<String, Object>>> kernel(KernelApiException e) {
        HttpStatus status = HttpStatus.resolve(e.status()) == null ? HttpStatus.BAD_GATEWAY : HttpStatus.valueOf(e.status());
        LOGGER.warn("Appel Kernel en échec ({}) : {}", e.status(), e.getMessage());
        return reponse(status, "Le service Kernel a refusé la requête.", null);
    }

    /** Erreurs HTTP standard (route inconnue, méthode non supportée...) : on garde leur code 4xx. */
    @ExceptionHandler(ResponseStatusException.class)
    public Mono<ResponseEntity<Map<String, Object>>> statut(ResponseStatusException e) {
        HttpStatus status = HttpStatus.resolve(e.getStatusCode().value());
        if (status == null || status.is5xxServerError()) {
            return inattendue(e);
        }
        return reponse(status, e.getReason() == null ? status.getReasonPhrase() : e.getReason(), null);
    }

    /** Filet de sécurité : journalisé en détail, renvoyé sans détail. */
    @ExceptionHandler(Exception.class)
    public Mono<ResponseEntity<Map<String, Object>>> inattendue(Exception e) {
        LOGGER.error("Erreur inattendue", e);
        return reponse(HttpStatus.INTERNAL_SERVER_ERROR, "Une erreur interne est survenue.", null);
    }
}
