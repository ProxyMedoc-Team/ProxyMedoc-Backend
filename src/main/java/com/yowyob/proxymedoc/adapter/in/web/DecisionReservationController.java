package com.yowyob.proxymedoc.adapter.in.web;

import java.time.LocalDate;
import java.util.Map;
import org.springframework.web.bind.annotation.*;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.service.DecisionReservationService;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/reservations/{id}")
public class DecisionReservationController {

    private final DecisionReservationService decisions;
    private final UtilisateurCourant courant;

    public DecisionReservationController(DecisionReservationService decisions, UtilisateurCourant courant) {
        this.decisions = decisions;
        this.courant = courant;
    }

    public record Acceptation(LocalDate dateRetrait) {
    }

    public record Refus(String motif) {
    }

    @PostMapping("/accepter")
    public Mono<Map<String, Object>> accepter(@PathVariable Long id, @RequestBody Acceptation a) {
        return courant.requis()
                .flatMap(u -> decisions.accepter(id, u, a.dateRetrait()))
                .map(date -> Map.<String, Object>of("id", id, "statut", "VALIDE", "dateRetrait", date));
    }

    @PostMapping("/refuser")
    public Mono<Map<String, Object>> refuser(@PathVariable Long id, @RequestBody Refus r) {
        return courant.requis()
                .flatMap(u -> decisions.refuser(id, u, r.motif()))
                .thenReturn(Map.<String, Object>of("id", id, "statut", "REFUSEE"));
    }

    @GetMapping("/code")
    public Mono<Map<String, Object>> code(@PathVariable Long id) {
        return courant.requis()
                .flatMap(u -> decisions.code(id, u))
                .map(code -> Map.<String, Object>of("codeRetrait", code));
    }
}
