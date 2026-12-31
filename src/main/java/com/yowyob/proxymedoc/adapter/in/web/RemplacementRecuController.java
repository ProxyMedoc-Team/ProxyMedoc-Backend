package com.yowyob.proxymedoc.adapter.in.web;

import java.util.Map;
import org.springframework.web.bind.annotation.*;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.service.RemplacementRecuService;
import com.yowyob.proxymedoc.domain.model.ModeReglement;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/recus")
public class RemplacementRecuController {

    private final RemplacementRecuService remplacements;
    private final UtilisateurCourant courant;

    public RemplacementRecuController(RemplacementRecuService remplacements, UtilisateurCourant courant) {
        this.remplacements = remplacements;
        this.courant = courant;
    }

    public record Correction(String motif, ModeReglement mode, String reference) {
    }

    @PostMapping("/{id}/remplacer")
    public Mono<Map<String, Object>> remplacer(@PathVariable Long id, @RequestBody Correction c) {
        return courant.requis()
                .flatMap(u -> remplacements.remplacer(id, u, c.motif(), c.mode(), c.reference()))
                .map(nouveau -> Map.<String, Object>of("id", nouveau, "remplace", id));
    }
}
