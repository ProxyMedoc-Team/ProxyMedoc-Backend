package com.yowyob.proxymedoc.adapter.in.web;

import java.time.LocalDate;
import java.util.Map;
import org.springframework.web.bind.annotation.*;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.service.ReorientationService;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/reservations/{id}")
public class ReorientationController {

    private final ReorientationService reorientations;
    private final UtilisateurCourant courant;

    public ReorientationController(ReorientationService reorientations, UtilisateurCourant courant) {
        this.reorientations = reorientations;
        this.courant = courant;
    }

    public record Reorientation(Long pharmacieId, LocalDate dateLimite) {
    }

    @PostMapping("/reorienter")
    public Mono<Map<String, Object>> reorienter(@PathVariable Long id, @RequestBody Reorientation r) {
        return courant.requis()
                .flatMap(u -> reorientations.reorienter(id, u, r.pharmacieId(), r.dateLimite()))
                .map(nouvelle -> Map.<String, Object>of(
                        "id", nouvelle.getId(),
                        "statut", nouvelle.getStatut(),
                        "dateLimite", nouvelle.getDateExpiration()));
    }
}
