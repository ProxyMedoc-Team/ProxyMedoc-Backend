package com.yowyob.proxymedoc.application.service;

import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.out.JournalAuditPort;
import com.yowyob.proxymedoc.domain.model.EvenementAudit;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/**
 * AUD-01 : produit les entrées du journal d'audit, limitées aux identifiants opaques, actions et
 * statuts (jamais de contenu médical). À appeler dans la transaction de l'action auditée : si
 * l'écriture du journal échoue, l'action est annulée avec elle.
 *
 * <p>Convention de l'acteur système (docs/AUDIT.md) : une action sans utilisateur (tâche planifiée,
 * données de démonstration) est enregistrée avec l'acteur {@value #ACTEUR_SYSTEME} et le rôle
 * {@value #ROLE_SYSTEME}. Un refus d'accès anonyme utilise le même identifiant avec le rôle
 * {@value #ROLE_ANONYME}.
 */
@Component
public class AuditMetier {

    public static final String ACTEUR_SYSTEME = "0";
    public static final String ROLE_SYSTEME = "SYSTEM";
    public static final String ROLE_ANONYME = "ANONYME";

    private final JournalAuditPort journal;

    public AuditMetier(JournalAuditPort journal) {
        this.journal = journal;
    }

    public Mono<Void> enregistrer(Utilisateur acteur, String objetType, Object objetId, String action,
                                 String ancienStatut, String nouveauStatut) {
        return enregistrer(acteur, null, null, objetType, objetId, action, ancienStatut, nouveauStatut);
    }

    /** Action d'un utilisateur ; {@code acteur == null} est enregistré sous l'acteur système. */
    public Mono<Void> enregistrer(Utilisateur acteur, String contexteType, Object contexteId, String objetType,
                                 Object objetId, String action, String ancienStatut, String nouveauStatut) {
        if (acteur == null) {
            return enregistrerSysteme(contexteType, contexteId, objetType, objetId, action, ancienStatut, nouveauStatut);
        }
        if (acteur.getId() == null || acteur.getRole() == null) {
            return Mono.error(new IllegalArgumentException("Un acteur identifié est requis pour l'audit métier"));
        }
        return ecrire(acteur.getId().toString(), acteur.getRole().name(), contexteType, contexteId,
                objetType, objetId, action, ancienStatut, nouveauStatut);
    }

    public Mono<Void> enregistrerSysteme(String contexteType, Object contexteId, String objetType, Object objetId,
                                         String action, String ancienStatut, String nouveauStatut) {
        return ecrire(ACTEUR_SYSTEME, ROLE_SYSTEME, contexteType, contexteId, objetType, objetId,
                action, ancienStatut, nouveauStatut);
    }

    /**
     * AUD-05 : refus d'accès. L'objet est la requête elle-même (son correlationId) : ni chemin, ni
     * message, qui pourraient contenir des données personnelles. {@code nature} vaut 403, 403-role
     * ou 404-tiers ; elle est rangée dans le nouveau statut.
     */
    public Mono<Void> enregistrerRefus(Utilisateur acteur, String methode, String nature, String correlationId) {
        String acteurId = acteur == null || acteur.getId() == null ? ACTEUR_SYSTEME : acteur.getId().toString();
        String role = acteur == null || acteur.getRole() == null ? ROLE_ANONYME : acteur.getRole().name();
        return ecrire(acteurId, role, null, null, "REQUETE", correlationId, "ACCES_REFUSE",
                methode, "REFUS_" + nature.toUpperCase().replace('-', '_'));
    }

    private Mono<Void> ecrire(String acteurId, String role, String contexteType, Object contexteId,
                              String objetType, Object objetId, String action, String ancienStatut,
                              String nouveauStatut) {
        return Mono.defer(() -> journal.enregistrer(new EvenementAudit(UUID.randomUUID(), acteurId, role,
                        contexteType, chaine(contexteId), objetType, chaine(objetId), action,
                        ancienStatut, nouveauStatut, Instant.now(), null)))
                .then();
    }

    private static String chaine(Object valeur) {
        return valeur == null ? null : valeur.toString();
    }
}
