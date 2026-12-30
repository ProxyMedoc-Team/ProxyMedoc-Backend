package com.yowyob.proxymedoc.application.service;

import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.application.port.out.CriteresAudit;
import com.yowyob.proxymedoc.application.port.out.JournalAuditPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.model.EvenementAudit;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

@Service
public class ConsultationAuditService {

    private final JournalAuditPort journal;

    public ConsultationAuditService(JournalAuditPort journal) {
        this.journal = journal;
    }

    public Mono<Page<EvenementAudit>> consulter(Utilisateur lecteur, String acteur, String objet,
                                                Instant du, Instant au, Pagination pagination) {
        if (lecteur == null || lecteur.getId() == null || lecteur.getRole() == null) {
            throw new AccesRefuseException("Profil ProxyMédoc requis");
        }
        if (du != null && au != null && du.isAfter(au)) {
            throw new IllegalArgumentException("La date de début doit précéder la date de fin");
        }

        String id = lecteur.getId().toString();
        String acteurFiltre = acteur;
        String contexteType = null;
        String contexteId = null;
        switch (lecteur.getRole()) {
            case PATIENT -> acteurFiltre = id;
            case PHARMACIE -> {
                if (lecteur.getPharmacieId() == null) {
                    throw new AccesRefuseException("Contexte officine requis");
                }
                contexteType = "OFFICINE";
                contexteId = lecteur.getPharmacieId().toString();
            }
            case ADMIN -> {
            }
            default -> throw new AccesRefuseException("Consultation du journal non autorisée");
        }
        if (acteur != null && lecteur.getRole() == Role.PATIENT && !acteur.equals(id)) {
            return Mono.just(new Page<>(List.of(), pagination.page(), pagination.taille(), 0));
        }
        return journal.consulter(new CriteresAudit(acteurFiltre, objet, du, au, contexteType, contexteId), pagination);
    }
}
