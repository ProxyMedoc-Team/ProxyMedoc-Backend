package com.yowyob.proxymedoc.adapter.in.web;

import static com.yowyob.proxymedoc.adapter.in.web.Listes.TRI_DATE;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.Tri;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.ConformiteUseCase;
import reactor.core.publisher.Mono;

/** Bloc 7 — CNF-02 : l'administrateur traite les demandes d'effacement (décision motivée). */
@RestController
@RequestMapping("/api/admin/effacements")
public class AdminEffacementController {

    public record DecisionRequest(String decision, String motif) {
    }

    private final ConformiteUseCase conformite;
    private final UtilisateurCourant courant;

    public AdminEffacementController(ConformiteUseCase conformite, UtilisateurCourant courant) {
        this.conformite = conformite;
        this.courant = courant;
    }

    /** ?statut=EN_ATTENTE|ACCEPTEE|REFUSEE&page=&taille= ; les plus anciennes d'abord. */
    @GetMapping
    public Mono<Map<String, Object>> lister(@RequestParam(required = false) String statut,
                                            @RequestParam(required = false) Integer page,
                                            @RequestParam(required = false) Integer taille,
                                            @RequestParam(required = false) String tri) {
        return courant.requis()
                .flatMap(u -> conformite.effacements(u, statut, Pagination.de(page, taille, Tri.lire(tri, TRI_DATE, null))))
                .map(p -> Payloads.page(p, PayloadsConformite::effacement));
    }

    /** { decision: ACCEPTER|REFUSER, motif } ; 409 si déjà décidée. */
    @PostMapping("/{id}/decider")
    public Mono<Map<String, Object>> decider(@PathVariable Long id, @RequestBody(required = false) DecisionRequest r) {
        return courant.requis()
                .flatMap(u -> conformite.decider(u, id, r == null ? null : r.decision(), r == null ? null : r.motif()))
                .map(PayloadsConformite::effacement);
    }
}
