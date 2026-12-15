package com.yowyob.proxymedoc.adapter.out.cartographie;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import com.yowyob.proxymedoc.application.port.out.CartographiePort;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.service.Geo;
import reactor.core.publisher.Mono;

/**
 * Client OpenRouteService (HeiGIT) : distances routières, itinéraires et géocodage, limités au
 * Cameroun. Depuis le 24/11/2026, l'API est servie par api.heigit.org (/openrouteservice/v2/...
 * pour le routage, /pelias/v1/... pour le géocodage). Sans clé, ou en cas d'échec, chaque méthode
 * renvoie un résultat vide.
 */
@Component
public class OrsCartographieAdapter implements CartographiePort {

    private static final Logger LOGGER = LoggerFactory.getLogger(OrsCartographieAdapter.class);
    private static final String PAYS = "CMR";
    private static final Duration DELAI = Duration.ofSeconds(10);
    private static final ParameterizedTypeReference<Map<String, Object>> JSON = new ParameterizedTypeReference<>() {
    };

    private final String cle;
    private final WebClient client;

    public OrsCartographieAdapter(@Value("${openrouteservice.api-key:}") String cle,
                                  @Value("${openrouteservice.base-url:https://api.heigit.org}") String baseUrl) {
        this.cle = cle;
        this.client = WebClient.builder().baseUrl(baseUrl.replaceAll("/+$", "")).build();
    }

    private boolean actif() {
        return cle != null && !cle.isBlank();
    }

    private Mono<Map<String, Object>> post(String chemin, Map<String, Object> corps, String operation) {
        return client.post().uri(chemin)
                .header(HttpHeaders.AUTHORIZATION, cle)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(corps)
                .retrieve()
                .bodyToMono(JSON)
                .timeout(DELAI)
                .onErrorResume(e -> journaliser(operation, e));
    }

    private Mono<Map<String, Object>> journaliser(String operation, Throwable e) {
        if (e instanceof WebClientResponseException http) {
            String corps = http.getResponseBodyAsString().replaceAll("\\s+", " ");
            LOGGER.warn("OpenRouteService {} : HTTP {} {}", operation, http.getStatusCode().value(),
                    corps.substring(0, Math.min(200, corps.length())));
        } else {
            LOGGER.warn("OpenRouteService {} indisponible : {}", operation, e.toString());
        }
        return Mono.empty();
    }

    @Override
    public Mono<Map<Long, Double>> distancesRoutieres(double lat, double lon, List<Pharmacie> pharmacies) {
        List<Pharmacie> valides = pharmacies == null ? List.of() : pharmacies.stream()
                .filter(p -> p.getLatitude() != null && p.getLongitude() != null).toList();
        if (!actif() || valides.isEmpty()) {
            return Mono.empty();
        }
        List<List<Double>> points = new ArrayList<>();
        points.add(List.of(lon, lat));
        valides.forEach(p -> points.add(List.of(p.getLongitude(), p.getLatitude())));
        List<Integer> destinations = new ArrayList<>();
        for (int i = 1; i <= valides.size(); i++) {
            destinations.add(i);
        }
        Map<String, Object> corps = Map.of("locations", points, "sources", List.of(0), "destinations", destinations,
                "metrics", List.of("distance"), "units", "km");
        return post("/openrouteservice/v2/matrix/driving-car", corps, "matrix").flatMap(reponse -> {
            if (!(reponse.get("distances") instanceof List<?> lignes) || lignes.isEmpty()
                    || !(lignes.get(0) instanceof List<?> ligne)) {
                return Mono.empty();
            }
            Map<Long, Double> resultat = new HashMap<>();
            for (int i = 0; i < ligne.size() && i < valides.size(); i++) {
                if (ligne.get(i) instanceof Number n) {
                    resultat.put(valides.get(i).getId(), n.doubleValue());
                }
            }
            return Mono.just(resultat);
        });
    }

    @Override
    public Mono<Itineraire> itineraire(double depLat, double depLon, double arrLat, double arrLon) {
        if (!actif()) {
            return Mono.empty();
        }
        // Le point de départ (GPS) peut être loin d'une route carrossable : on accepte jusqu'à 2 km.
        Map<String, Object> corps = Map.of(
                "coordinates", List.of(List.of(depLon, depLat), List.of(arrLon, arrLat)),
                "radiuses", List.of(2000, 2000));
        return post("/openrouteservice/v2/directions/driving-car/geojson", corps, "directions").flatMap(reponse -> {
            try {
                List<?> features = (List<?>) reponse.get("features");
                if (features == null || features.isEmpty()) {
                    return Mono.empty();
                }
                Map<?, ?> feature = (Map<?, ?>) features.get(0);
                List<?> coordonnees = (List<?>) ((Map<?, ?>) feature.get("geometry")).get("coordinates");
                List<List<Double>> trace = new ArrayList<>();
                for (Object c : coordonnees) {
                    List<?> paire = (List<?>) c;
                    // [lat, lon] pour Leaflet
                    trace.add(List.of(((Number) paire.get(1)).doubleValue(), ((Number) paire.get(0)).doubleValue()));
                }
                Map<?, ?> resume = (Map<?, ?>) ((Map<?, ?>) feature.get("properties")).get("summary");
                double km = resume != null && resume.get("distance") instanceof Number d ? d.doubleValue() / 1000.0 : 0;
                double min = resume != null && resume.get("duration") instanceof Number t ? t.doubleValue() / 60.0 : 0;
                return Mono.just(new Itineraire(trace, km, min));
            } catch (ClassCastException | NullPointerException e) {
                LOGGER.warn("OpenRouteService directions : réponse inattendue ({})", e.toString());
                return Mono.empty();
            }
        });
    }

    @Override
    public Mono<List<Lieu>> rechercherLieux(String texte, Double focusLat, Double focusLon) {
        if (!actif() || texte == null || texte.isBlank()) {
            return Mono.empty();
        }
        boolean avecFocus = focusLat != null && focusLon != null && Geo.estAuCameroun(focusLat, focusLon);
        return client.get()
                .uri(u -> {
                    u.path("/pelias/v1/autocomplete")
                            .queryParam("api_key", cle)
                            .queryParam("text", texte.trim())
                            .queryParam("boundary.country", PAYS)
                            .queryParam("size", 8);
                    if (avecFocus) {
                        u.queryParam("focus.point.lat", focusLat).queryParam("focus.point.lon", focusLon);
                    }
                    return u.build();
                })
                .retrieve().bodyToMono(JSON).timeout(DELAI)
                .onErrorResume(e -> journaliser("autocomplete", e))
                .map(reponse -> lieux(reponse).stream().distinct().toList());
    }

    @Override
    public Mono<Lieu> lieuProche(double lat, double lon) {
        if (!actif()) {
            return Mono.empty();
        }
        return client.get()
                .uri(u -> u.path("/pelias/v1/reverse")
                        .queryParam("api_key", cle)
                        .queryParam("point.lat", lat)
                        .queryParam("point.lon", lon)
                        .queryParam("size", 1)
                        .build())
                .retrieve().bodyToMono(JSON).timeout(DELAI)
                .onErrorResume(e -> journaliser("reverse", e))
                .flatMap(reponse -> {
                    List<Lieu> trouves = lieux(reponse);
                    if (trouves.isEmpty()) {
                        return Mono.empty();
                    }
                    String label = trouves.get(0).label();
                    return Mono.just(new Lieu(label.startsWith("Près de") || !label.contains(",") ? label : "Près de " + label, lat, lon));
                });
    }

    /** Convertit une réponse GeoJSON Pelias en lieux au Cameroun, au libellé court (« Nom, Ville »). */
    private static List<Lieu> lieux(Map<String, Object> reponse) {
        if (reponse == null || !(reponse.get("features") instanceof List<?> features)) {
            return List.of();
        }
        List<Lieu> resultat = new ArrayList<>();
        for (Object f : features) {
            if (!(f instanceof Map<?, ?> feature)
                    || !(feature.get("geometry") instanceof Map<?, ?> geometrie)
                    || !(geometrie.get("coordinates") instanceof List<?> coords) || coords.size() < 2
                    || !(feature.get("properties") instanceof Map<?, ?> props)) {
                continue;
            }
            double lon = ((Number) coords.get(0)).doubleValue();
            double lat = ((Number) coords.get(1)).doubleValue();
            String nom = Objects.toString(props.get("name"), null);
            String ville = Objects.toString(props.get("locality"), Objects.toString(props.get("county"), null));
            String label = nom == null ? ville : (ville == null || nom.equalsIgnoreCase(ville) ? nom : nom + ", " + ville);
            if (label != null && PAYS.equals(props.get("country_a")) && Geo.estAuCameroun(lat, lon)) {
                resultat.add(new Lieu(label, lat, lon));
            }
        }
        return resultat;
    }
}
