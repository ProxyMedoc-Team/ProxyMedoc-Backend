package com.yowyob.proxymedoc.adapter.in.web;

import java.time.LocalDate;
import java.util.Map;
import org.springframework.web.bind.annotation.*;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.service.ControleVersion;
import com.yowyob.proxymedoc.application.service.DecisionReservationService;
import com.yowyob.proxymedoc.domain.model.StatutReservation;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/reservations/{id}")
public class DecisionReservationController {

    private final DecisionReservationService decisions;
    private final UtilisateurCourant courant;
    private final ControleVersion controle;

    public DecisionReservationController(DecisionReservationService decisions, UtilisateurCourant courant,
                                         ControleVersion controle) {
        this.decisions = decisions;
        this.courant = courant;
        this.controle = controle;
    }

    public record Version(Long version) {
    }

    public record Acceptation(Long version, LocalDate dateRetrait) {
    }

    public record Refus(Long version, String motif) {
    }

    @PostMapping("/accepter")
    public Mono<Map<String, Object>> accepter(@PathVariable Long id, @RequestBody Acceptation a) {
        return courant.requis()
                .flatMap(u -> controle.avec(id, a.version(), decisions.accepter(id, u, a.dateRetrait())))
                .map(date -> Map.<String, Object>of("id", id, "statut", "VALIDE", "dateRetrait", date));
    }

    @PostMapping("/refuser")
    public Mono<Map<String, Object>> refuser(@PathVariable Long id, @RequestBody Refus r) {
        return courant.requis()
                .flatMap(u -> controle.avec(id, r.version(), decisions.refuser(id, u, r.motif())))
                .thenReturn(Map.<String, Object>of("id", id, "statut", "REFUSEE"));
    }

    @PostMapping("/preparer")
    public Mono<Map<String, Object>> preparer(@PathVariable Long id, @RequestBody Version v) {
        return avancer(id, v.version(), StatutReservation.EN_PREPARATION);
    }

    @PostMapping("/prete")
    public Mono<Map<String, Object>> prete(@PathVariable Long id, @RequestBody Version v) {
        return avancer(id, v.version(), StatutReservation.PRETE);
    }

    private Mono<Map<String, Object>> avancer(Long id, Long version, StatutReservation statut) {
        return courant.requis()
                .flatMap(u -> controle.avec(id, version, decisions.avancer(id, u, statut)))
                .thenReturn(Map.<String, Object>of("id", id, "statut", statut));
    }

    @GetMapping("/code")
    public Mono<Map<String, Object>> code(@PathVariable Long id) {
        return courant.requis()
                .flatMap(u -> decisions.code(id, u))
                .map(code -> Map.<String, Object>of("codeRetrait", code));
    }
}
