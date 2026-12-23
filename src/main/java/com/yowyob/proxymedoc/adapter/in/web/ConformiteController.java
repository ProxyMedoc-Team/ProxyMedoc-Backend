package com.yowyob.proxymedoc.adapter.in.web;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.ConformiteUseCase;
import com.yowyob.proxymedoc.application.port.out.BoiteReceptionPort.Lecteur;
import reactor.core.publisher.Mono;

/** Bloc 7 — CNF-01 (export) et CNF-02 (effacement), pour le patient connecté seulement. */
@RestController
@RequestMapping("/api/patients/me")
public class ConformiteController {

    public record EffacementRequest(String motif) {
    }

    private final ConformiteUseCase conformite;
    private final UtilisateurCourant courant;

    public ConformiteController(ConformiteUseCase conformite, UtilisateurCourant courant) {
        this.conformite = conformite;
        this.courant = courant;
    }

    /** JSON téléchargeable : profil, ordonnances, réservations (et leurs messages), reçus… */
    @GetMapping(value = "/export", produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<Map<String, Object>>> exporter() {
        return courant.requis()
                .zipWith(courant.session(), (u, s) -> new Lecteur(u, s.jeton()))
                .flatMap(conformite::exporter)
                .map(e -> ResponseEntity.ok()
                        .header(HttpHeaders.CONTENT_DISPOSITION,
                                "attachment; filename=\"proxymedoc-mes-donnees-" + LocalDate.now() + ".json\"")
                        .body(PayloadsConformite.export(e, LocalDateTime.now())));
    }

    @PostMapping("/effacement")
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<Map<String, Object>> demanderEffacement(@RequestBody(required = false) EffacementRequest r) {
        return courant.requis()
                .flatMap(u -> conformite.demanderEffacement(u, r == null ? null : r.motif()))
                .map(PayloadsConformite::effacement);
    }

    /** Suivi des demandes et motif de la décision. */
    @GetMapping("/effacements")
    public Mono<List<Map<String, Object>>> mesEffacements() {
        return courant.requis()
                .flatMap(conformite::mesEffacements)
                .map(l -> l.stream().map(PayloadsConformite::effacement).toList());
    }
}
