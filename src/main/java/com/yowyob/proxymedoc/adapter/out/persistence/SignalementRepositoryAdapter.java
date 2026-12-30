package com.yowyob.proxymedoc.adapter.out.persistence;

import java.util.List;
import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.application.port.out.SignalementRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.Signalement;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
class SignalementRepositoryAdapter implements SignalementRepositoryPort {

    private final SignalementR2dbcRepository repository;

    SignalementRepositoryAdapter(SignalementR2dbcRepository repository) {
        this.repository = repository;
    }

    @Override
    public Mono<Signalement> save(Signalement signalement) {
        return repository.save(Entites.versEntite(signalement, SignalementEntity.class, SignalementEntity::new))
                .cast(Signalement.class);
    }

    @Override
    public Mono<Signalement> findById(Long id) {
        return repository.findById(id).cast(Signalement.class);
    }

    @Override
    public Flux<Signalement> duPatient(Long patientId) {
        return repository.findByPatientIdOrderByCreeLeDescIdDesc(patientId).cast(Signalement.class);
    }

    @Override
    public Mono<Page<Signalement>> deLOfficine(Long pharmacieId, Signalement.Statut statut, Pagination p) {
        Mono<Long> total = statut == null ? repository.compter(pharmacieId)
                : repository.compterParStatut(pharmacieId, statut.name());
        Mono<List<Signalement>> contenu = (statut == null
                ? (p.inverse(true) ? repository.pageInverse(pharmacieId, p.taille(), p.decalage()) : repository.page(pharmacieId, p.taille(), p.decalage()))
                : (p.inverse(true) ? repository.pageParStatutInverse(pharmacieId, statut.name(), p.taille(), p.decalage()) : repository.pageParStatut(pharmacieId, statut.name(), p.taille(), p.decalage())))
                .cast(Signalement.class)
                .collectList();
        return Mono.zip(contenu, total).map(t -> new Page<>(t.getT1(), p.page(), p.taille(), t.getT2()));
    }

    @Override
    public Mono<Boolean> traiter(Signalement s) {
        return repository.traiter(s.getId(), s.getReponse(), s.getTraitePar(), s.getTraiteLe()).map(n -> n > 0);
    }
}
