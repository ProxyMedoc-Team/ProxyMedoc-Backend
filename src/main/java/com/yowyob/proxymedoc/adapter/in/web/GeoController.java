package com.yowyob.proxymedoc.adapter.in.web;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.yowyob.proxymedoc.application.port.in.GeocodageUseCase;
import reactor.core.publisher.Mono;

/** Géocodage limité au Cameroun ; la clé OpenRouteService n'est jamais envoyée au navigateur. */
@RestController
@RequestMapping("/api/geo")
public class GeoController {

    private final GeocodageUseCase geocodage;

    public GeoController(GeocodageUseCase geocodage) {
        this.geocodage = geocodage;
    }

    /** GET /api/geo/recherche?q=Nlongkak&lat=3.87&lon=11.51 → [{label, lat, lon}]. */
    @GetMapping("/recherche")
    public Mono<List<Map<String, Object>>> rechercher(@RequestParam String q, @RequestParam(required = false) Double lat,
                                                      @RequestParam(required = false) Double lon) {
        return geocodage.rechercher(q, lat, lon).map(lieux -> lieux.stream()
                .map(l -> Map.<String, Object>of("label", l.label(), "lat", l.lat(), "lon", l.lon()))
                .toList());
    }

    /** GET /api/geo/inverse?lat=..&lon=.. → {auCameroun, label} (label null si inconnu). */
    @GetMapping("/inverse")
    public Mono<Map<String, Object>> inverse(@RequestParam double lat, @RequestParam double lon) {
        return geocodage.decrire(lat, lon).map(p -> {
            Map<String, Object> m = new HashMap<>();
            m.put("auCameroun", p.auCameroun());
            m.put("label", p.label());
            return m;
        });
    }
}
