package com.yowyob.proxymedoc.application.port.out;

import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.domain.model.DemandeEffacement;
import com.yowyob.proxymedoc.domain.model.Pagination;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Demandes d'effacement (CNF-02). */
public interface DemandeEffacementRepositoryPort {

    Mono<DemandeEffacement> save(DemandeEffacement demande);

    Mono<DemandeEffacement> findById(Long id);

    /** Les demandes du patient, les plus récentes d'abord. */
    Flux<DemandeEffacement> duPatient(Long patientId);

    /** Toutes les demandes, ou celles d'un statut ; les plus anciennes d'abord (file à traiter). */
    Mono<Page<DemandeEffacement>> page(DemandeEffacement.Statut statut, Pagination pagination);
}
