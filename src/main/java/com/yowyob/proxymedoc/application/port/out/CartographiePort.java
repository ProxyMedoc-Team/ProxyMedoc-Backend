package com.yowyob.proxymedoc.application.port.out;

import java.util.List;
import java.util.Map;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import reactor.core.publisher.Mono;

/**
 * Itinéraires, distances routières et géocodage (OpenRouteService), limités au Cameroun. Chaque
 * méthode renvoie un résultat vide si le service est indisponible : l'application se rabat alors
 * sur la distance à vol d'oiseau.
 */
public interface CartographiePort {

    record Itineraire(List<List<Double>> points, double distanceKm, double dureeMin) {
    }

    record Lieu(String label, double lat, double lon) {
    }

    /** Distances par la route (km) entre l'origine et chaque pharmacie, par id de pharmacie. */
    Mono<Map<Long, Double>> distancesRoutieres(double lat, double lon, List<Pharmacie> pharmacies);

    /** Tracé [lat, lon] suivant les routes ; vide si indisponible. */
    Mono<Itineraire> itineraire(double depLat, double depLon, double arrLat, double arrLon);

    Mono<List<Lieu>> rechercherLieux(String texte, Double focusLat, Double focusLon);

    /** Nom lisible du lieu le plus proche (« Près de Rond-point Nlongkak, Yaoundé ») ; vide si inconnu. */
    Mono<Lieu> lieuProche(double lat, double lon);
}
