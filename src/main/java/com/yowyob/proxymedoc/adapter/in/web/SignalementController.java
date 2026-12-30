package com.yowyob.proxymedoc.adapter.in.web;

import static com.yowyob.proxymedoc.adapter.in.web.Listes.TRI_DATE;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.Tri;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.SignalementsUseCase;
import com.yowyob.proxymedoc.application.port.in.SignalementsUseCase.DemandeSignalement;
import reactor.core.publisher.Mono;

/**
 * Bloc 7 — SIG-01 : le patient signale (/api/signalements), l'officine traite
 * (/api/officine/signalements) sans connaître l'identité du patient.
 */
@RestController
public class SignalementController {

    public record SignalementRequest(Long pharmacieId, String type, Long offreId, String message) {
    }

    public record TraitementRequest(String reponse) {
    }

    private final SignalementsUseCase signalements;
    private final UtilisateurCourant courant;

    public SignalementController(SignalementsUseCase signalements, UtilisateurCourant courant) {
        this.signalements = signalements;
        this.courant = courant;
    }

    @PostMapping("/api/signalements")
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<Map<String, Object>> signaler(@RequestBody(required = false) SignalementRequest r) {
        SignalementRequest d = r == null ? new SignalementRequest(null, null, null, null) : r;
        return courant.requis()
                .flatMap(u -> signalements.signaler(u, new DemandeSignalement(d.pharmacieId(), d.type(), d.offreId(),
                        d.message())))
                .map(PayloadsConformite::signalementPatient);
    }

    /** Les signalements du patient et les réponses des officines. */
    @GetMapping("/api/signalements/me")
    public Mono<List<Map<String, Object>>> mesSignalements() {
        return courant.requis()
                .flatMap(signalements::mesSignalements)
                .map(l -> l.stream().map(PayloadsConformite::signalementPatient).toList());
    }

    /** ?statut=OUVERT|TRAITE&page=&taille= ; les plus récents d'abord. */
    @GetMapping("/api/officine/signalements")
    public Mono<Map<String, Object>> deMonOfficine(@RequestParam(required = false) String statut,
                                                   @RequestParam(required = false) Integer page,
                                                   @RequestParam(required = false) Integer taille,
                                                   @RequestParam(required = false) String tri) {
        return courant.requis()
                .flatMap(u -> signalements.deMonOfficine(u, statut, Pagination.de(page, taille, Tri.lire(tri, TRI_DATE, null))))
                .map(p -> Payloads.page(p, PayloadsConformite::signalementOfficine));
    }

    /** { reponse } ; 404 si le signalement est celui d'une autre officine, 409 s'il est déjà traité. */
    @PostMapping("/api/officine/signalements/{id}/traiter")
    public Mono<Map<String, Object>> traiter(@PathVariable Long id, @RequestBody(required = false) TraitementRequest r) {
        return courant.requis()
                .flatMap(u -> signalements.traiter(u, id, r == null ? null : r.reponse()))
                .map(PayloadsConformite::signalementOfficine);
    }
}
