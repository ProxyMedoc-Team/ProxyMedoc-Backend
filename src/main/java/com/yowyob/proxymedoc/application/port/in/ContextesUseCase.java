package com.yowyob.proxymedoc.application.port.in;

import java.util.List;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.RoleOfficine;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/** Bloc 1 — IDN-08 : contextes du compte (patient, officines) et choix du contexte actif. */
public interface ContextesUseCase {

    /**
     * Un espace dans lequel le compte peut agir. {@code role} : PATIENT, PHARMACIE (une officine),
     * MEDECIN ou ADMIN. Pour une officine : son id, son nom, son statut et le rôle qu'on y tient.
     */
    record Contexte(Role role, Long pharmacieId, String pharmacieNom, StatutPharmacie statutPharmacie,
                    RoleOfficine roleOfficine, boolean actif) {
    }

    Mono<List<Contexte>> contextes(Utilisateur courant);

    /**
     * Choisit le contexte : {@code pharmacieId} null = patient. Enregistré sur le compte et appliqué
     * dès la requête suivante. Renvoie le profil vu dans le nouveau contexte.
     */
    Mono<Utilisateur> choisir(Utilisateur courant, Long pharmacieId);
}
