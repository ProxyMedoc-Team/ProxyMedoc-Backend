package com.yowyob.proxymedoc.application.port.out;

import java.time.LocalDateTime;
import com.yowyob.proxymedoc.domain.model.MembreOfficine;
import com.yowyob.proxymedoc.domain.model.StatutMembre;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Bloc 1 — IDN-06 : personnel d'officine. */
public interface MembreOfficineRepositoryPort {

    Mono<MembreOfficine> findById(Long id);

    Mono<MembreOfficine> save(MembreOfficine membre);

    /** Invitations en attente et membres actifs de l'officine, les plus anciens d'abord. */
    Flux<MembreOfficine> enCoursDe(Long pharmacieId);

    /** Invitation ou appartenance en cours pour cet email dans cette officine (au plus une). */
    Mono<MembreOfficine> enCours(Long pharmacieId, String email);

    /** Appartenances actives du compte. */
    Flux<MembreOfficine> actifsDe(Long utilisateurId);

    Mono<MembreOfficine> actif(Long utilisateurId, Long pharmacieId);

    /** Invitations en attente adressées à ce compte (par son id ou son email). */
    Flux<MembreOfficine> invitationsPour(Long utilisateurId, String email);

    /** Comptes des membres actifs (notifications de l'officine). */
    Flux<Long> utilisateursActifs(Long pharmacieId);

    /**
     * Changement conditionnel : n'aboutit que si le statut est toujours {@code attendu} (une seule
     * décision gagne). {@code utilisateurId} fixe le compte à l'acceptation ; {@code retirePar}
     * renseigne un retrait ou une annulation.
     */
    Mono<Boolean> changerStatut(Long id, StatutMembre attendu, StatutMembre nouveau, Long utilisateurId,
                                Long retirePar, LocalDateTime date);
}
