package com.yowyob.proxymedoc.adapter.out.persistence;

import com.yowyob.proxymedoc.domain.model.Role;
import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
class UtilisateurRepositoryAdapter implements UtilisateurRepositoryPort {

    private final UtilisateurR2dbcRepository repository;

    UtilisateurRepositoryAdapter(UtilisateurR2dbcRepository repository) {
        this.repository = repository;
    }

    @Override
    public Mono<Utilisateur> findById(Long id) {
        return repository.findById(id).cast(Utilisateur.class);
    }

    @Override
    public Mono<Utilisateur> save(Utilisateur objet) {
        UtilisateurEntity entite = Entites.versEntite(objet, UtilisateurEntity.class, UtilisateurEntity::new);
        if (objet instanceof com.yowyob.proxymedoc.domain.model.UtilisateurEnContexte vue) {
            // IDN-08 : on enregistre le compte, jamais le rôle ou l'officine du contexte choisi.
            entite.setRole(vue.roleDuCompte());
            entite.setPharmacieId(vue.pharmacieDuCompte());
        }
        return repository.save(entite).cast(Utilisateur.class);
    }

    @Override
    public Mono<Utilisateur> findByKernelSubject(String kernelSubject) {
        return repository.findByKernelSubject(kernelSubject).cast(Utilisateur.class);
    }

    @Override
    public Mono<Utilisateur> findByEmail(String email) {
        return repository.findByEmail(email).cast(Utilisateur.class);
    }

    @Override
    public Flux<Utilisateur> findAllById(Iterable<Long> ids) {
        return repository.findAllById(ids).cast(Utilisateur.class);
    }

    @Override
    public Flux<Utilisateur> findByRole(Role role) {
        return repository.findByRole(role.name()).cast(Utilisateur.class);
    }

    @Override
    public Flux<Utilisateur> findByPharmacieId(Long pharmacieId) {
        return repository.findByPharmacieId(pharmacieId).cast(Utilisateur.class);
    }

    @Override
    public Mono<Long> countByRole(Role role) {
        return repository.countByRole(role.name());
    }
}
