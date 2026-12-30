package com.yowyob.proxymedoc.adapter.in.web;

import static com.yowyob.proxymedoc.adapter.in.web.Listes.TRI_DATE;
import com.yowyob.proxymedoc.domain.model.Tri;
import java.util.Locale;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.PharmaciesUseCase;
import com.yowyob.proxymedoc.domain.model.DecisionAgrement;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import reactor.core.publisher.Mono;

/**
 * Bloc 1 — PHA-02 : agrément des officines par l'administration. Une officine non validée ou
 * suspendue n'apparaît dans aucune recherche et ne reçoit plus de demandes ; le titulaire est notifié.
 */
@RestController
@RequestMapping("/api/admin/pharmacies")
public class AdminPharmacieController {

    private final PharmaciesUseCase pharmacies;
    private final UtilisateurCourant courant;

    public AdminPharmacieController(PharmaciesUseCase pharmacies, UtilisateurCourant courant) {
        this.pharmacies = pharmacies;
        this.courant = courant;
    }

    /** Corps facultatif de valider / rouvrir, obligatoire (motif) pour rejeter / suspendre. */
    public record MotifRequest(String motif) {
    }

    /** statut : EN_ATTENTE (défaut), VALIDEE, SUSPENDUE, REJETEE ou TOUTES ; les plus anciennes d'abord. */
    @GetMapping
    public Mono<Map<String, Object>> lister(@RequestParam(required = false) String statut,
                                            @RequestParam(required = false) Integer page,
                                            @RequestParam(required = false) Integer taille,
                                            @RequestParam(required = false) String tri) {
        StatutPharmacie s = statut(statut);
        return pharmacies.parStatut(s, Pagination.de(page, taille, Tri.lire(tri, TRI_DATE, null)))
                .map(p -> Payloads.page(p, ph -> Payloads.pharmacieDto(ph, true)));
    }

    @PostMapping("/{id}/valider")
    public Mono<Map<String, Object>> valider(@PathVariable Long id) {
        return decider(id, DecisionAgrement.VALIDER, null);
    }

    @PostMapping("/{id}/rejeter")
    public Mono<Map<String, Object>> rejeter(@PathVariable Long id, @RequestBody(required = false) MotifRequest r) {
        return decider(id, DecisionAgrement.REJETER, r);
    }

    @PostMapping("/{id}/suspendre")
    public Mono<Map<String, Object>> suspendre(@PathVariable Long id, @RequestBody(required = false) MotifRequest r) {
        return decider(id, DecisionAgrement.SUSPENDRE, r);
    }

    @PostMapping("/{id}/rouvrir")
    public Mono<Map<String, Object>> rouvrir(@PathVariable Long id) {
        return decider(id, DecisionAgrement.ROUVRIR, null);
    }

    private Mono<Map<String, Object>> decider(Long id, DecisionAgrement decision, MotifRequest r) {
        return courant.requis()
                .flatMap(admin -> pharmacies.deciderAgrement(admin, id, decision, r == null ? null : r.motif()))
                .map(p -> Payloads.pharmacieDto(p, true));
    }

    private static StatutPharmacie statut(String valeur) {
        if (valeur == null || valeur.isBlank()) {
            return StatutPharmacie.EN_ATTENTE;
        }
        if ("TOUTES".equalsIgnoreCase(valeur.trim())) {
            return null;
        }
        try {
            return StatutPharmacie.valueOf(valeur.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("statut doit valoir EN_ATTENTE, VALIDEE, SUSPENDUE, REJETEE ou TOUTES");
        }
    }
}
