package com.yowyob.proxymedoc.application.service;

import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.out.MembreOfficineRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.model.evenement.Cible;
import reactor.core.publisher.Flux;

/**
 * NOT-01 : traduit une {@link Cible} en comptes, au moment de l'envoi (un membre retiré entre-temps
 * n'est plus prévenu).
 */
@Component
public class DestinatairesNotification {

    private final UtilisateurRepositoryPort utilisateurs;
    private final MembreOfficineRepositoryPort membres;

    public DestinatairesNotification(UtilisateurRepositoryPort utilisateurs, MembreOfficineRepositoryPort membres) {
        this.utilisateurs = utilisateurs;
        this.membres = membres;
    }

    public Flux<Utilisateur> resoudre(Cible cible) {
        return switch (cible) {
            case Cible.Compte c -> c.utilisateurId() == null ? Flux.empty() : utilisateurs.findById(c.utilisateurId()).flux();
            case Cible.Officine o -> officine(o.pharmacieId());
            case Cible.Admins a -> utilisateurs.findByRole(Role.ADMIN);
        };
    }

    /** Le titulaire qui a ouvert l'officine et son personnel actif (IDN-06), une fois chacun. */
    private Flux<Utilisateur> officine(Long pharmacieId) {
        if (pharmacieId == null) {
            return Flux.empty();
        }
        Flux<Utilisateur> titulaires = utilisateurs.findByPharmacieId(pharmacieId)
                .filter(u -> u.getRole() == Role.PHARMACIE);
        Flux<Utilisateur> personnel = membres.utilisateursActifs(pharmacieId).concatMap(utilisateurs::findById);
        return Flux.concat(titulaires, personnel).distinct(Utilisateur::getId);
    }
}
