package com.yowyob.proxymedoc.application.port.in;

import java.util.List;
import com.yowyob.proxymedoc.domain.model.MembreOfficine;
import com.yowyob.proxymedoc.domain.model.RoleOfficine;
import com.yowyob.proxymedoc.domain.model.StatutMembre;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/** Bloc 1 — IDN-06 : personnel d'officine (titulaire, préparateur). */
public interface PersonnelUseCase {

    /**
     * Une ligne du personnel. {@code id} est null pour le titulaire qui a ouvert l'officine
     * ({@code fondateur}) : il ne peut pas être retiré. {@code compte} est null tant qu'une
     * invitation n'est pas acceptée par un compte existant.
     */
    record Membre(Long id, MembreOfficine membre, Utilisateur compte, RoleOfficine role, StatutMembre statut,
                  boolean fondateur) {
    }

    /** Une invitation reçue, avec le nom de l'officine. */
    record Invitation(MembreOfficine membre, String pharmacieNom) {
    }

    /** Titulaire : le personnel de son officine (fondateur, membres actifs, invitations en attente). */
    Mono<List<Membre>> personnel(Utilisateur titulaire);

    /** Titulaire : invite un compte par son email (le compte peut ne pas encore exister). */
    Mono<Membre> inviter(Utilisateur titulaire, String email, String role);

    /** Titulaire : annule une invitation ou retire un membre ; effet immédiat. */
    Mono<Void> retirer(Utilisateur titulaire, Long membreId);

    /** Invitations en attente adressées au compte connecté. */
    Mono<List<Invitation>> mesInvitations(Utilisateur compte);

    Mono<Invitation> accepter(Utilisateur compte, Long invitationId);

    Mono<Invitation> refuser(Utilisateur compte, Long invitationId);

}
