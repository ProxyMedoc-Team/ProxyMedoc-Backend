package com.yowyob.proxymedoc.adapter.in.web;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.ContextesUseCase;
import reactor.core.publisher.Mono;

/**
 * Bloc 1 — IDN-08 : contexte actif. Une même personne peut être patiente et membre d'une ou
 * plusieurs officines ; ses droits dépendent du contexte choisi. Le choix est enregistré sur le
 * compte et vaut dès la requête suivante, sur tous ses appareils.
 */
@RestController
@RequestMapping("/api/auth")
public class ContexteController {

    private final ContextesUseCase contextes;
    private final UtilisateurCourant courant;

    public ContexteController(ContextesUseCase contextes, UtilisateurCourant courant) {
        this.contextes = contextes;
        this.courant = courant;
    }

    /** {"pharmacieId": 12} pour une officine, {"pharmacieId": null} (ou corps vide) pour patient. */
    public record ContexteRequest(Long pharmacieId) {
    }

    @GetMapping("/contextes")
    public Mono<List<Map<String, Object>>> lister() {
        return courant.requis().flatMap(contextes::contextes)
                .map(liste -> liste.stream().map(Payloads::contexte).toList());
    }

    @PostMapping("/contexte")
    public Mono<Map<String, Object>> choisir(@RequestBody(required = false) ContexteRequest r) {
        return courant.requis()
                .flatMap(u -> contextes.choisir(u, r == null ? null : r.pharmacieId()))
                .map(u -> {
                    Map<String, Object> m = new HashMap<>();
                    m.put("success", true);
                    m.put("user", Payloads.utilisateur(u));
                    return m;
                });
    }
}
