package com.yowyob.proxymedoc.adapter.in.web;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.AlertesUseCase;
import com.yowyob.proxymedoc.application.port.in.AlertesUseCase.DemandeAlerte;
import reactor.core.publisher.Mono;

/** NOT-04 : alertes « de nouveau disponible » du patient (rôle PATIENT). */
@RestController
@RequestMapping("/api/alertes")
public class AlerteController {

    /**
     * Corps de création : {@code medicamentId} (fiche vue dans une recherche) ou
     * {@code denomination} + {@code dosage} + {@code forme} ; zone {@code lat}, {@code lon},
     * {@code rayonKm} (5 par défaut, 20 au plus).
     */
    public record AlerteRequest(Long medicamentId, String denomination, String dosage, String forme,
                                Double lat, Double lon, Double rayonKm) {
    }

    private final AlertesUseCase alertes;
    private final UtilisateurCourant courant;

    public AlerteController(AlertesUseCase alertes, UtilisateurCourant courant) {
        this.alertes = alertes;
        this.courant = courant;
    }

    @GetMapping
    public Mono<List<Map<String, Object>>> mesAlertes() {
        LocalDateTime maintenant = LocalDateTime.now();
        return courant.requis().flatMap(alertes::mesAlertes)
                .map(liste -> liste.stream().map(a -> Payloads.alerte(a, maintenant)).toList());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<Map<String, Object>> creer(@RequestBody(required = false) AlerteRequest r) {
        if (r == null) {
            return Mono.error(new IllegalArgumentException("Corps de requête requis"));
        }
        return courant.requis()
                .flatMap(p -> alertes.creer(p, new DemandeAlerte(r.medicamentId(), r.denomination(), r.dosage(),
                        r.forme(), r.lat(), r.lon(), r.rayonKm())))
                .map(a -> Payloads.alerte(a, LocalDateTime.now()));
    }

    @DeleteMapping("/{id}")
    public Mono<Map<String, Object>> supprimer(@PathVariable Long id) {
        return courant.requis().flatMap(p -> alertes.supprimer(p, id))
                .thenReturn(Map.of("success", true, "message", "Alerte supprimée"));
    }
}
