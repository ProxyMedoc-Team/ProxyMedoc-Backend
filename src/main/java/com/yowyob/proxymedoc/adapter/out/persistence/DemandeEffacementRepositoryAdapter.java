package com.yowyob.proxymedoc.adapter.out.persistence;

import java.util.List;
import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.application.port.out.DemandeEffacementRepositoryPort;
import com.yowyob.proxymedoc.domain.model.DemandeEffacement;
import com.yowyob.proxymedoc.domain.model.Pagination;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
class DemandeEffacementRepositoryAdapter implements DemandeEffacementRepositoryPort {

    private final DemandeEffacementR2dbcRepository repository;

    DemandeEffacementRepositoryAdapter(DemandeEffacementR2dbcRepository repository) {
        this.repository = repository;
    }

    @Override
    public Mono<DemandeEffacement> save(DemandeEffacement demande) {
        return repository.save(Entites.versEntite(demande, DemandeEffacementEntity.class, DemandeEffacementEntity::new))
                .cast(DemandeEffacement.class);
    }

    @Override
    public Mono<DemandeEffacement> findById(Long id) {
        return repository.findById(id).cast(DemandeEffacement.class);
    }

    @Override
    public Flux<DemandeEffacement> duPatient(Long patientId) {
        return repository.findByPatientIdOrderByCreeLeDescIdDesc(patientId).cast(DemandeEffacement.class);
    }

    @Override
    public Mono<Page<DemandeEffacement>> page(DemandeEffacement.Statut statut, Pagination p) {
        Mono<Long> total = statut == null ? repository.count() : repository.countByStatut(statut.name());
        Mono<List<DemandeEffacement>> contenu = (statut == null
                ? (p.inverse(false) ? repository.pageInverse(p.taille(), p.decalage()) : repository.page(p.taille(), p.decalage()))
                : (p.inverse(false) ? repository.pageParStatutInverse(statut.name(), p.taille(), p.decalage()) : repository.pageParStatut(statut.name(), p.taille(), p.decalage())))
                .cast(DemandeEffacement.class)
                .collectList();
        return Mono.zip(contenu, total).map(t -> new Page<>(t.getT1(), p.page(), p.taille(), t.getT2()));
    }
}
