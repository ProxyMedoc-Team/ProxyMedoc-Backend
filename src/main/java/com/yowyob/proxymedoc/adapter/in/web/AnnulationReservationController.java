package com.yowyob.proxymedoc.adapter.in.web;

import java.util.Map;
import org.springframework.web.bind.annotation.*;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.service.AnnulationReservationService;
import com.yowyob.proxymedoc.application.service.ControleVersion;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/reservations/{id}")
public class AnnulationReservationController {

    private final AnnulationReservationService annulations;
    private final UtilisateurCourant courant;
    private final ControleVersion controle;

    public AnnulationReservationController(AnnulationReservationService annulations, UtilisateurCourant courant,
                                           ControleVersion controle) {
        this.annulations = annulations;
        this.courant = courant;
        this.controle = controle;
    }

    public record Annulation(Long version) {
    }

    @PostMapping("/annuler")
    public Mono<Map<String, Object>> annuler(@PathVariable Long id, @RequestBody Annulation a) {
        return courant.requis()
                .flatMap(u -> controle.avec(id, a.version(), annulations.annuler(id, u)))
                .thenReturn(Map.<String, Object>of("id", id, "statut", "ANNULEE"));
    }
}
