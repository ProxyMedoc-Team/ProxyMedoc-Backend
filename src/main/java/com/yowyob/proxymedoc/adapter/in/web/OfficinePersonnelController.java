package com.yowyob.proxymedoc.adapter.in.web;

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
import com.yowyob.proxymedoc.application.port.in.PersonnelUseCase;
import reactor.core.publisher.Mono;

/** Bloc 1 — IDN-06 : le titulaire gère le personnel de son officine (titulaires, préparateurs). */
@RestController
@RequestMapping("/api/officine/personnel")
public class OfficinePersonnelController {

    private final PersonnelUseCase personnel;
    private final UtilisateurCourant courant;

    public OfficinePersonnelController(PersonnelUseCase personnel, UtilisateurCourant courant) {
        this.personnel = personnel;
        this.courant = courant;
    }

    /** {"email": "...", "role": "PREPARATEUR" (défaut) | "TITULAIRE"}. */
    public record InvitationRequest(String email, String role) {
    }

    @GetMapping
    public Mono<List<Map<String, Object>>> lister() {
        return courant.requis().flatMap(personnel::personnel)
                .map(liste -> liste.stream().map(Payloads::membre).toList());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<Map<String, Object>> inviter(@RequestBody(required = false) InvitationRequest r) {
        return courant.requis()
                .flatMap(t -> personnel.inviter(t, r == null ? null : r.email(), r == null ? null : r.role()))
                .map(Payloads::membre);
    }

    /** Annule une invitation en attente ou retire un membre : il perd l'accès dès sa requête suivante. */
    @DeleteMapping("/{id}")
    public Mono<Map<String, Object>> retirer(@PathVariable Long id) {
        return courant.requis().flatMap(t -> personnel.retirer(t, id))
                .thenReturn(Map.of("success", true, "message", "Membre retiré"));
    }
}
