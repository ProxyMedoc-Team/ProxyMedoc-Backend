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
import com.yowyob.proxymedoc.application.port.in.HorairesUseCase;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.StatutGarde;
import reactor.core.publisher.Mono;

/** Bloc 2 — PHA-03 : l'administration valide ou rejette les gardes déclarées par les officines. */
@RestController
@RequestMapping("/api/admin/gardes")
public class AdminGardeController {

    private final HorairesUseCase horaires;
    private final UtilisateurCourant courant;

    public AdminGardeController(HorairesUseCase horaires, UtilisateurCourant courant) {
        this.horaires = horaires;
        this.courant = courant;
    }

    public record RejetRequest(String motif) {
    }

    /** statut : EN_ATTENTE (défaut), VALIDEE, REJETEE, ANNULEE ou TOUTES. */
    @GetMapping
    public Mono<Map<String, Object>> lister(@RequestParam(required = false) String statut,
                                            @RequestParam(required = false) Integer page,
                                            @RequestParam(required = false) Integer taille,
                                            @RequestParam(required = false) String tri) {
        StatutGarde s = statut(statut);
        return horaires.gardes(s, Pagination.de(page, taille, Tri.lire(tri, TRI_DATE, null))).map(p -> Payloads.page(p, Payloads::garde));
    }

    @PostMapping("/{id}/valider")
    public Mono<Map<String, Object>> valider(@PathVariable Long id) {
        return courant.requis().flatMap(u -> horaires.validerGarde(u, id)).map(Payloads::garde);
    }

    @PostMapping("/{id}/rejeter")
    public Mono<Map<String, Object>> rejeter(@PathVariable Long id, @RequestBody(required = false) RejetRequest r) {
        return courant.requis().flatMap(u -> horaires.rejeterGarde(u, id, r == null ? null : r.motif())).map(Payloads::garde);
    }

    private static StatutGarde statut(String valeur) {
        if (valeur == null || valeur.isBlank()) {
            return StatutGarde.EN_ATTENTE;
        }
        if ("TOUTES".equalsIgnoreCase(valeur.trim())) {
            return null;
        }
        try {
            return StatutGarde.valueOf(valeur.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("statut doit valoir EN_ATTENTE, VALIDEE, REJETEE, ANNULEE ou TOUTES");
        }
    }
}
