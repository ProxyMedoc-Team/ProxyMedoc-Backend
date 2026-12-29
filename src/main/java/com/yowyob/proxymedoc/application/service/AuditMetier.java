package com.yowyob.proxymedoc.application.service;

import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.out.JournalAuditPort;
import com.yowyob.proxymedoc.domain.model.EvenementAudit;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/** Produit des entrées d'audit limitées aux identifiants opaques, actions et statuts. */
@Component
public class AuditMetier {

    private final JournalAuditPort journal;

    public AuditMetier(JournalAuditPort journal) {
        this.journal = journal;
    }

    public Mono<Void> enregistrer(Utilisateur acteur, String objetType, Object objetId, String action,
                                 String ancienStatut, String nouveauStatut) {
        return enregistrer(acteur, null, null, objetType, objetId, action, ancienStatut, nouveauStatut);
    }

    public Mono<Void> enregistrer(Utilisateur acteur, String contexteType, Object contexteId, String objetType,
                                 Object objetId, String action, String ancienStatut, String nouveauStatut) {
        if (acteur == null || acteur.getId() == null || acteur.getRole() == null) {
            return Mono.error(new IllegalArgumentException("Un acteur identifié est requis pour l'audit métier"));
        }
        return enregistrer(acteur.getId().toString(), acteur.getRole().name(), contexteType, contexteId,
                objetType, objetId, action, ancienStatut, nouveauStatut);
    }

    public Mono<Void> enregistrerComme(String acteurId, String role, String contexteType, Object contexteId,
                                       String objetType, Object objetId, String action, String ancienStatut,
                                       String nouveauStatut) {
        return enregistrer(acteurId, role, contexteType, contexteId, objetType, objetId,
                action, ancienStatut, nouveauStatut);
    }

    public Mono<Void> enregistrerSysteme(String contexteType, Object contexteId, String objetType, Object objetId,
                                         String action, String ancienStatut, String nouveauStatut) {
        return enregistrer("0", "SYSTEM", contexteType, contexteId, objetType, objetId,
                action, ancienStatut, nouveauStatut);
    }

    private Mono<Void> enregistrer(String acteurId, String role, String contexteType, Object contexteId,
                                   String objetType, Object objetId, String action, String ancienStatut,
                                   String nouveauStatut) {
        try {
            EvenementAudit evenement = new EvenementAudit(UUID.randomUUID(), acteurId, role,
                    contexteType, chaine(contexteId), objetType, chaine(objetId), action,
                    ancienStatut, nouveauStatut, Instant.now(), null);
            return journal.enregistrer(evenement).then();
        } catch (IllegalArgumentException e) {
            return Mono.error(e);
        }
    }

    private static String chaine(Object valeur) {
        return valeur == null ? null : valeur.toString();
    }
}