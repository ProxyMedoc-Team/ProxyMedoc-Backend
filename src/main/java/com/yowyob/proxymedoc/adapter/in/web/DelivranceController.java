package com.yowyob.proxymedoc.adapter.in.web;

import java.util.Map;
import org.springframework.web.bind.annotation.*;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.service.ControleVersion;
import com.yowyob.proxymedoc.application.service.DelivranceService;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/reservations/{id}")
public class DelivranceController {

    private final DelivranceService delivrances;
    private final UtilisateurCourant courant;
    private final ControleVersion controle;

    public DelivranceController(DelivranceService delivrances, UtilisateurCourant courant,
                                ControleVersion controle) {
        this.delivrances = delivrances;
        this.courant = courant;
        this.controle = controle;
    }

    @PostMapping("/delivrer")
    public Mono<Map<String, Object>> delivrer(@PathVariable Long id, @RequestBody DelivranceService.Demande demande) {
        return courant.requis()
                .flatMap(u -> controle.avec(id, demande.version(), delivrances.delivrer(id, u, demande)))
                .map(numero -> Map.<String, Object>of("id", id, "statut", "RETIREE", "recu", numero));
    }
}
