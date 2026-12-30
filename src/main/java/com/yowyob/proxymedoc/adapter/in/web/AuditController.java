package com.yowyob.proxymedoc.adapter.in.web;

import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.application.service.ConsultationAuditService;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.model.EvenementAudit;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.model.VerificationAudit;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api")
public class AuditController {

    private static final Pattern IDENTIFIANT = Pattern.compile(
            "(?:[0-9]{1,20}|[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})");

    private final UtilisateurCourant courant;
    private final ConsultationAuditService audit;
    private final com.yowyob.proxymedoc.application.port.out.JournalAuditPort journal;

    public AuditController(UtilisateurCourant courant, ConsultationAuditService audit,
                           com.yowyob.proxymedoc.application.port.out.JournalAuditPort journal) {
        this.courant = courant;
        this.audit = audit;
        this.journal = journal;
    }

    @GetMapping("/admin/audit/verification")
    public Mono<VerificationAudit> verifierIntegrite() {
        return courant.requis().flatMap(utilisateur -> {
            if (utilisateur.getRole() != Role.ADMIN) {
                return Mono.error(new AccesRefuseException("Vérification réservée aux administrateurs"));
            }
            return journal.verifierIntegrite();
        });
    }

    @GetMapping("/audit")
    public Mono<Page<EvenementAuditDto>> consulter(
            @RequestParam(required = false) String acteur,
            @RequestParam(required = false) String objet,
            @RequestParam(required = false) Instant du,
            @RequestParam(required = false) Instant au,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer taille) {
        validerIdentifiant("acteur", acteur);
        validerIdentifiant("objet", objet);
        Pagination pagination = Pagination.de(page, taille);
        return courant.requis().flatMap(utilisateur ->
                audit.consulter(utilisateur, acteur, objet, du, au, pagination)
                        .map(resultat -> resultat.map(evenement -> dto(evenement, utilisateur))));
    }

    private static void validerIdentifiant(String champ, String valeur) {
        if (valeur != null && !IDENTIFIANT.matcher(valeur).matches()) {
            throw new IllegalArgumentException(champ + " doit être un identifiant numérique ou UUID opaque");
        }
    }

    private static EvenementAuditDto dto(EvenementAudit evenement, Utilisateur lecteur) {
        boolean admin = lecteur.getRole() == Role.ADMIN;
        String idLecteur = lecteur.getId().toString();
        return new EvenementAuditDto(
                evenement.id(),
                admin || evenement.acteurId().equals(idLecteur) ? evenement.acteurId() : null,
                evenement.role(),
                evenement.contexteType(),
                admin ? evenement.contexteId() : contexteVisible(evenement, lecteur),
                evenement.objetType(),
                admin ? evenement.objetId() : null,
                evenement.action(),
                evenement.ancienStatut(),
                evenement.nouveauStatut(),
                evenement.dateUtc(),
                admin ? evenement.correlationId() : null);
    }

    private static String contexteVisible(EvenementAudit evenement, Utilisateur lecteur) {
        if (lecteur.getRole() == Role.PHARMACIE
                && "OFFICINE".equals(evenement.contexteType())
                && lecteur.getPharmacieId() != null
                && lecteur.getPharmacieId().toString().equals(evenement.contexteId())) {
            return evenement.contexteId();
        }
        return null;
    }

    public record EvenementAuditDto(
            UUID id,
            String acteurId,
            String role,
            String contexteType,
            String contexteId,
            String objetType,
            String objetId,
            String action,
            String ancienStatut,
            String nouveauStatut,
            Instant dateUtc,
            String correlationId) {
    }
}
