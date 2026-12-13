package com.yowyob.proxymedoc.application.service;

import java.util.List;
import org.springframework.stereotype.Service;
import com.yowyob.proxymedoc.application.port.in.GeocodageUseCase;
import com.yowyob.proxymedoc.application.port.out.CartographiePort;
import com.yowyob.proxymedoc.application.port.out.CartographiePort.Lieu;
import com.yowyob.proxymedoc.domain.service.Geo;
import reactor.core.publisher.Mono;

@Service
public class GeocodageService implements GeocodageUseCase {

    private static final int LONGUEUR_MAX = 100;

    private final CartographiePort cartographie;

    public GeocodageService(CartographiePort cartographie) {
        this.cartographie = cartographie;
    }

    @Override
    public Mono<List<Lieu>> rechercher(String texte, Double lat, Double lon) {
        String t = texte == null ? "" : texte.trim();
        if (t.length() < 2) {
            return Mono.just(List.of());
        }
        return cartographie.rechercherLieux(t.length() > LONGUEUR_MAX ? t.substring(0, LONGUEUR_MAX) : t, lat, lon)
                .defaultIfEmpty(List.of());
    }

    /** auCameroun est calculé localement, même si le géocodage est indisponible (label null). */
    @Override
    public Mono<PositionDecrite> decrire(double lat, double lon) {
        if (!Geo.estAuCameroun(lat, lon)) {
            return Mono.just(new PositionDecrite(false, null));
        }
        return cartographie.lieuProche(lat, lon)
                .map(l -> new PositionDecrite(true, l.label()))
                .defaultIfEmpty(new PositionDecrite(true, null));
    }
}
