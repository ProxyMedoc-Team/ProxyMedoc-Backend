package com.yowyob.proxymedoc.adapter.out.persistence;

import java.time.LocalDateTime;
import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.AlerteDisponibiliteRepositoryPort;
import com.yowyob.proxymedoc.domain.model.AlerteDisponibilite;
import com.yowyob.proxymedoc.domain.model.CleProduit;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
class AlerteDisponibiliteRepositoryAdapter implements AlerteDisponibiliteRepositoryPort {

    private final AlerteDisponibiliteR2dbcRepository repository;

    AlerteDisponibiliteRepositoryAdapter(AlerteDisponibiliteR2dbcRepository repository) {
        this.repository = repository;
    }

    @Override
    public Mono<AlerteDisponibilite> save(AlerteDisponibilite alerte) {
        return repository.save(Entites.versEntite(alerte, AlerteDisponibiliteEntity.class, AlerteDisponibiliteEntity::new))
                .cast(AlerteDisponibilite.class);
    }

    @Override
    public Mono<AlerteDisponibilite> findById(Long id) {
        return repository.findById(id).cast(AlerteDisponibilite.class);
    }

    @Override
    public Flux<AlerteDisponibilite> duPatient(Long patientId) {
        return repository.duPatient(patientId).cast(AlerteDisponibilite.class);
    }

    @Override
    public Mono<Long> nombreActives(Long patientId, LocalDateTime maintenant) {
        return repository.nombreActives(patientId, maintenant);
    }

    @Override
    public Mono<Boolean> existeEnAttente(Long patientId, CleProduit produit, LocalDateTime maintenant) {
        return repository.existeEnAttente(patientId, produit.denomination(), produit.dosage(), produit.forme(), maintenant);
    }

    @Override
    public Mono<Void> clorerExpirees(Long patientId, CleProduit produit, LocalDateTime maintenant) {
        return repository.clorerExpirees(patientId, produit.denomination(), produit.dosage(), produit.forme(), maintenant)
                .then();
    }

    @Override
    public Flux<AlerteDisponibilite> enAttentePour(CleProduit produit, LocalDateTime maintenant) {
        return repository.enAttentePour(produit.denomination(), produit.dosage(), produit.forme(), maintenant)
                .cast(AlerteDisponibilite.class);
    }

    @Override
    public Mono<Boolean> declencher(Long id, Long pharmacieId, LocalDateTime maintenant) {
        return repository.declencher(id, pharmacieId, maintenant).map(n -> n > 0);
    }

    @Override
    public Mono<Boolean> supprimer(Long id, Long patientId, LocalDateTime maintenant) {
        return repository.supprimer(id, patientId, maintenant).map(n -> n > 0);
    }
}
