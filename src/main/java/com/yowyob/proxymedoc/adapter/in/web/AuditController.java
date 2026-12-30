package com.yowyob.proxymedoc.adapter.in.web;

import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.Tri;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.AuditUseCase;
import com.yowyob.proxymedoc.domain.model.EntreeJournalAudit;
import com.yowyob.proxymedoc.domain.model.EvenementAudit;
import com.yowyob.proxymedoc.domain.model.VerificationAudit;
import reactor.core.publisher.Mono;

/** Bloc 6 : contrôle (AUD-02) et consultation (AUD-03) du journal d'audit. */
@RestController
public class AuditController {

    private final AuditUseCase audit;
    private final UtilisateurCourant courant;

    public AuditController(AuditUseCase audit, UtilisateurCourant courant) {
        this.audit = audit;
        this.courant = courant;
    }

    /** AUD-02 (admin) : { valide, lignesVerifiees, premiereRupture: { rang, raison } | null }. */
    @GetMapping("/api/admin/audit/verification")
    public Mono<Map<String, Object>> verification() {
        return courant.requis().flatMap(audit::verifier).map(AuditController::verification);
    }

    /**
     * AUD-03 : ?acteur=&objet=TYPE|TYPE:id&du=AAAA-MM-JJ&au=AAAA-MM-JJ&page=&taille=, les plus récents
     * d'abord. Admin : tout ; titulaire : son officine ; les autres : leurs propres actions.
     */
    @GetMapping("/api/audit")
    public Mono<Map<String, Object>> historique(
            @RequestParam(required = false) String acteur,
            @RequestParam(required = false) String objet,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer taille,
            @RequestParam(required = false) String tri) {
        Pagination pagination = Pagination.de(page, taille, Tri.lire(tri, Listes.TRI_DATE, null));
        return courant.requis().flatMap(u -> audit.historique(u, acteur, objet, du, au, pagination)
                .map(p -> Payloads.page(p, e -> entree(e, u.estAdmin()))));
    }

    static Map<String, Object> verification(VerificationAudit v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("valide", v.valide());
        m.put("lignesVerifiees", v.lignesVerifiees());
        m.put("premiereRupture", v.premiereRupture() == null ? null
                : Map.of("rang", v.premiereRupture().rang(), "raison", v.premiereRupture().raison()));
        return m;
    }

    /** L'adresse IP est une donnée personnelle : seul l'admin la voit. */
    static Map<String, Object> entree(EntreeJournalAudit e, boolean admin) {
        EvenementAudit ev = e.evenement();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", ev.id());
        m.put("rang", e.rang());
        m.put("date", ev.dateUtc());
        m.put("acteurId", ev.acteurId());
        m.put("role", ev.role());
        m.put("contexteType", ev.contexteType());
        m.put("contexteId", ev.contexteId());
        m.put("objetType", ev.objetType());
        m.put("objetId", ev.objetId());
        m.put("action", ev.action());
        m.put("ancienStatut", ev.ancienStatut());
        m.put("nouveauStatut", ev.nouveauStatut());
        m.put("correlationId", ev.correlationId());
        m.put("application", ev.application());
        if (admin) {
            m.put("ip", ev.ip());
        }
        return m;
    }
}
