package com.yowyob.proxymedoc.application.port.out;

import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.Signalement;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Signalements d'erreur (SIG-01). */
public interface SignalementRepositoryPort {

    Mono<Signalement> save(Signalement signalement);

    Mono<Signalement> findById(Long id);

    /** Les signalements du patient (export CNF-01), les plus récents d'abord. */
    Flux<Signalement> duPatient(Long patientId);

    /** Ceux de l'officine, ou d'un statut ; les plus récents d'abord. */
    Mono<Page<Signalement>> deLOfficine(Long pharmacieId, Signalement.Statut statut, Pagination pagination);

    /**
     * Enregistre le traitement seulement si le signalement est encore ouvert (deux membres qui
     * répondent en même temps : un seul gagne). {@code false} sinon.
     */
    Mono<Boolean> traiter(Signalement traite);
}
