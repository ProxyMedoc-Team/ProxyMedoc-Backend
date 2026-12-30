package com.yowyob.proxymedoc.adapter.in.web;

import static com.yowyob.proxymedoc.adapter.in.web.Listes.TRI_DATE;
import com.yowyob.proxymedoc.domain.model.Tri;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.HabilitationsUseCase;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.StatutHabilitation;
import reactor.core.publisher.Mono;

/**
 * Bloc 1 — IDN-05 : décisions de l'administration sur les habilitations. Une habilitation suspendue
 * ou expirée bloque immédiatement l'émission d'ordonnances (et la délivrance, bloc 4).
 */
@RestController
@RequestMapping("/api/admin/habilitations")
public class AdminHabilitationController {

    private final HabilitationsUseCase habilitations;
    private final UtilisateurCourant courant;

    public AdminHabilitationController(HabilitationsUseCase habilitations, UtilisateurCourant courant) {
        this.habilitations = habilitations;
        this.courant = courant;
    }

    public record ValidationRequest(LocalDate dateExpiration) {
    }

    public record MotifRequest(String motif) {
    }

    /** statut : DEMANDEE (défaut), VALIDEE, REJETEE, SUSPENDUE, EXPIREE ou TOUTES. */
    @GetMapping
    public Mono<Map<String, Object>> lister(@RequestParam(required = false) String statut,
                                            @RequestParam(required = false) Integer page,
                                            @RequestParam(required = false) Integer taille,
                                            @RequestParam(required = false) String tri) {
        StatutHabilitation s = statut(statut);
        return habilitations.parStatut(s, Pagination.de(page, taille, Tri.lire(tri, TRI_DATE, null))).map(p -> Payloads.page(p, Payloads::habilitation));
    }

    /** {"dateExpiration": "AAAA-MM-JJ"} (obligatoire, dans le futur). */
    @PostMapping("/{id}/valider")
    public Mono<Map<String, Object>> valider(@PathVariable Long id, @RequestBody(required = false) ValidationRequest r) {
        return courant.requis()
                .flatMap(admin -> habilitations.valider(admin, id, r == null ? null : r.dateExpiration()))
                .map(Payloads::habilitation);
    }

    @PostMapping("/{id}/rejeter")
    public Mono<Map<String, Object>> rejeter(@PathVariable Long id, @RequestBody(required = false) MotifRequest r) {
        return courant.requis().flatMap(admin -> habilitations.rejeter(admin, id, r == null ? null : r.motif()))
                .map(Payloads::habilitation);
    }

    @PostMapping("/{id}/suspendre")
    public Mono<Map<String, Object>> suspendre(@PathVariable Long id, @RequestBody(required = false) MotifRequest r) {
        return courant.requis().flatMap(admin -> habilitations.suspendre(admin, id, r == null ? null : r.motif()))
                .map(Payloads::habilitation);
    }

    @PostMapping("/{id}/reactiver")
    public Mono<Map<String, Object>> reactiver(@PathVariable Long id) {
        return courant.requis().flatMap(admin -> habilitations.reactiver(admin, id)).map(Payloads::habilitation);
    }

    /** Pièce justificative n° {numero} (à partir de 1), jamais mise en cache. */
    @GetMapping("/{id}/pieces/{numero}")
    public Mono<ResponseEntity<byte[]>> piece(@PathVariable Long id, @PathVariable int numero) {
        return habilitations.piece(id, numero)
                .map(f -> ResponseEntity.ok()
                        .contentType(MediaType.parseMediaType(f.contentType()))
                        .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"habilitation-" + id + "-" + numero + "\"")
                        .cacheControl(CacheControl.noStore())
                        .body(f.contenu()));
    }

    private static StatutHabilitation statut(String valeur) {
        if (valeur == null || valeur.isBlank()) {
            return StatutHabilitation.DEMANDEE;
        }
        if ("TOUTES".equalsIgnoreCase(valeur.trim())) {
            return null;
        }
        try {
            return StatutHabilitation.valueOf(valeur.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("statut doit valoir DEMANDEE, VALIDEE, REJETEE, SUSPENDUE, EXPIREE ou TOUTES");
        }
    }
}
