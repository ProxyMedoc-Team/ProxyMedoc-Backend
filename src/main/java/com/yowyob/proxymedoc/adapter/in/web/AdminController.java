package com.yowyob.proxymedoc.adapter.in.web;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.yowyob.proxymedoc.application.port.in.StatistiquesUseCase;
import reactor.core.publisher.Mono;

/** Tout /api/admin/** est réservé au rôle ADMIN (SecurityConfiguration). */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final StatistiquesUseCase statistiques;

    public AdminController(StatistiquesUseCase statistiques) {
        this.statistiques = statistiques;
    }

    @GetMapping("/stats")
    public Mono<Map<String, Object>> stats() {
        return statistiques.statistiques();
    }
}
