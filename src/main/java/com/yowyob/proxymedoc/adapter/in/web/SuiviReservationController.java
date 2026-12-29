package com.yowyob.proxymedoc.adapter.in.web;

import java.util.Map;
import org.springframework.web.bind.annotation.*;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.service.SuiviReservationService;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api")
public class SuiviReservationController {

    private final SuiviReservationService suivi;
    private final UtilisateurCourant courant;

    public SuiviReservationController(SuiviReservationService suivi, UtilisateurCourant courant) {
        this.suivi = suivi;
        this.courant = courant;
    }

    @GetMapping("/reservations/{id:[0-9]+}")
    public Mono<Map<String, Object>> reservation(@PathVariable("id") Long id) {
        return courant.requis().flatMap(u -> suivi.detail(id, u));
    }

    @GetMapping("/reservations/suivi")
    public Mono<Map<String, Object>> liste(@RequestParam(name = "statut", required = false) String statut,
                                           @RequestParam(name = "page", defaultValue = "0") int page,
                                           @RequestParam(name = "taille", defaultValue = "20") int taille) {
        return courant.requis().flatMap(u -> suivi.liste(u, statut, page, taille));
    }

    @GetMapping("/recus")
    public Mono<Map<String, Object>> recus(@RequestParam(name = "page", defaultValue = "0") int page,
                                           @RequestParam(name = "taille", defaultValue = "20") int taille) {
        return courant.requis().flatMap(u -> suivi.recus(u, page, taille));
    }

    @GetMapping("/recus/{id:[0-9]+}")
    public Mono<Map<String, Object>> recu(@PathVariable("id") Long id) {
        return courant.requis().flatMap(u -> suivi.recu(id, u));
    }
}
