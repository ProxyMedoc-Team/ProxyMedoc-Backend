package com.yowyob.proxymedoc.application.service;

import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.yowyob.proxymedoc.application.port.out.HabilitationPort;
import com.yowyob.proxymedoc.application.port.out.RecuRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.model.ModeReglement;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/** REG-03 : un reçu ne se modifie pas, il se remplace. Seul le règlement est corrigé. */
@Service
public class RemplacementRecuService {

    private final RecuRepositoryPort recus;
    private final HabilitationPort habilitations;
    private final AuditMetier audit;

    public RemplacementRecuService(RecuRepositoryPort recus, @Lazy HabilitationPort habilitations,
                                   AuditMetier audit) {
        this.recus = recus;
        this.habilitations = habilitations;
        this.audit = audit;
    }

    @Transactional
    public Mono<Long> remplacer(Long id, Utilisateur titulaire, String motif, ModeReglement mode, String reference) {
        if (motif == null || motif.isBlank()) {
            return Mono.error(new IllegalArgumentException("Le motif est requis"));
        }
        if (mode == null && (reference == null || reference.isBlank())) {
            return Mono.error(new IllegalArgumentException("Indiquez le mode ou la référence à corriger"));
        }
        return habilitations.estPharmacienHabilite(titulaire)
                .filter(Boolean::booleanValue)
                .switchIfEmpty(Mono.error(new AccesRefuseException("Seul un pharmacien titulaire habilité corrige")))
                .then(Mono.defer(() -> recus.remplacer(id, titulaire.getPharmacieId(), titulaire.getId(), motif,
                        mode == null ? null : mode.name(), reference)))
                .switchIfEmpty(Mono.error(new IntrouvableException("Reçu introuvable ou déjà annulé")))
                .flatMap(nouveau -> audit.enregistrer(titulaire, "OFFICINE", titulaire.getPharmacieId(),
                                "RECU", id, "RECU_REMPLACE", "EMIS", "ANNULE")
                        .thenReturn(nouveau));
    }
}
