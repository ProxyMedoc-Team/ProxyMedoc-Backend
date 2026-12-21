package com.yowyob.proxymedoc.adapter.in.web;

import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.PersonnelUseCase;
import reactor.core.publisher.Mono;

/**
 * Bloc 1 — IDN-06 : invitations à rejoindre une officine, reçues par le compte connecté. Après
 * acceptation, l'officine apparaît dans {@code GET /api/auth/contextes}.
 */
@RestController
@RequestMapping("/api/invitations")
public class InvitationController {

    private final PersonnelUseCase personnel;
    private final UtilisateurCourant courant;

    public InvitationController(PersonnelUseCase personnel, UtilisateurCourant courant) {
        this.personnel = personnel;
        this.courant = courant;
    }

    @GetMapping("/me")
    public Mono<List<Map<String, Object>>> miennes() {
        return courant.requis().flatMap(personnel::mesInvitations)
                .map(liste -> liste.stream().map(Payloads::invitation).toList());
    }

    @PostMapping("/{id}/accepter")
    public Mono<Map<String, Object>> accepter(@PathVariable Long id) {
        return courant.requis().flatMap(u -> personnel.accepter(u, id)).map(Payloads::invitation);
    }

    @PostMapping("/{id}/refuser")
    public Mono<Map<String, Object>> refuser(@PathVariable Long id) {
        return courant.requis().flatMap(u -> personnel.refuser(u, id)).map(Payloads::invitation);
    }
}
