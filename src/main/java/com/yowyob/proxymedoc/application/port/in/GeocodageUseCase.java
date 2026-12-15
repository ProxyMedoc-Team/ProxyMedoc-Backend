package com.yowyob.proxymedoc.application.port.in;

import java.util.List;
import com.yowyob.proxymedoc.application.port.out.CartographiePort.Lieu;
import reactor.core.publisher.Mono;

/** Géocodage limité au Cameroun (la clé OpenRouteService reste côté serveur). */
public interface GeocodageUseCase {

    record PositionDecrite(boolean auCameroun, String label) {
    }

    Mono<List<Lieu>> rechercher(String texte, Double lat, Double lon);

    Mono<PositionDecrite> decrire(double lat, double lon);
}
