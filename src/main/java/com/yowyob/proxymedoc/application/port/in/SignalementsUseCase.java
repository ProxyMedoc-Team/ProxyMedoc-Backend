package com.yowyob.proxymedoc.application.port.in;

import com.yowyob.proxymedoc.domain.model.Pagination;
import java.util.List;
import com.yowyob.proxymedoc.domain.model.Signalement;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/**
 * Bloc 7 — SIG-01 : le patient signale une erreur, l'officine y répond sans connaître son identité.
 * Un signalement d'une autre officine (ou d'un autre patient) → 404.
 */
public interface SignalementsUseCase {

    record DemandeSignalement(Long pharmacieId, String type, Long offreId, String message) {
    }

    Mono<Signalement> signaler(Utilisateur patient, DemandeSignalement demande);

    /** Les signalements du patient, avec la réponse de l'officine. */
    Mono<List<Signalement>> mesSignalements(Utilisateur patient);

    /** Membre de l'officine (titulaire ou préparateur) ; statut null = tous. */
    Mono<Page<Signalement>> deMonOfficine(Utilisateur membre, String statut, Pagination pagination);

    /** 409 si déjà traité. */
    Mono<Signalement> traiter(Utilisateur membre, Long id, String reponse);
}
