package com.yowyob.proxymedoc.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.List;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
class PharmacieRepositoryAdapter implements PharmacieRepositoryPort {

    // version + 1 : un enregistrement concurrent de la fiche (verrou optimiste) détecte la décision.
    private static final String CHANGER_STATUT = """
            UPDATE pharmacie
               SET statut = :nouveau, motif_statut = :motif, statut_maj_par = :auteur, statut_maj_le = :date,
                   version = version + 1
             WHERE id = :id AND statut = :attendu
            """;

    private final PharmacieR2dbcRepository repository;
    private final DatabaseClient db;

    PharmacieRepositoryAdapter(PharmacieR2dbcRepository repository, DatabaseClient db) {
        this.repository = repository;
        this.db = db;
    }

    @Override
    public Flux<Pharmacie> parDemandeur(Long demandeurId) {
        return repository.parDemandeur(demandeurId).cast(Pharmacie.class);
    }

    @Override
    public Mono<Page<Pharmacie>> parStatut(StatutPharmacie statut, Pagination p) {
        Mono<Long> total = statut == null ? repository.count() : repository.countByStatut(statut.name());
        Mono<List<Pharmacie>> contenu = (statut == null
                ? (p.inverse(false) ? repository.pageInverse(p.taille(), p.decalage()) : repository.page(p.taille(), p.decalage()))
                : (p.inverse(false) ? repository.pageParStatutInverse(statut.name(), p.taille(), p.decalage()) : repository.pageParStatut(statut.name(), p.taille(), p.decalage())))
                .cast(Pharmacie.class)
                .collectList();
        return Mono.zip(contenu, total).map(t -> new Page<>(t.getT1(), p.page(), p.taille(), t.getT2()));
    }

    @Override
    public Mono<Boolean> changerStatut(Long id, StatutPharmacie attendu, StatutPharmacie nouveau, String motif,
                                       Long auteurId, LocalDateTime date) {
        DatabaseClient.GenericExecuteSpec spec = db.sql(CHANGER_STATUT)
                .bind("id", id)
                .bind("attendu", attendu.name())
                .bind("nouveau", nouveau.name())
                .bind("date", date);
        spec = motif == null ? spec.bindNull("motif", String.class) : spec.bind("motif", motif);
        spec = auteurId == null ? spec.bindNull("auteur", Long.class) : spec.bind("auteur", auteurId);
        return spec.fetch().rowsUpdated().map(n -> n > 0);
    }

    @Override
    public Mono<Pharmacie> findById(Long id) {
        return repository.findById(id).cast(Pharmacie.class);
    }

    @Override
    public Mono<Pharmacie> save(Pharmacie objet) {
        return repository.save(Entites.versEntite(objet, PharmacieEntity.class, PharmacieEntity::new)).cast(Pharmacie.class);
    }

    @Override
    public Flux<Pharmacie> findAll() {
        return repository.findAll().cast(Pharmacie.class);
    }

    @Override
    public Flux<Pharmacie> findAllById(Iterable<Long> ids) {
        return repository.findAllById(ids).cast(Pharmacie.class);
    }

    @Override
    public Flux<Pharmacie> findByStatut(StatutPharmacie statut) {
        return repository.findByStatutOrderByNom(statut.name()).cast(Pharmacie.class);
    }

    @Override
    public Mono<Long> count() {
        return repository.count();
    }

    @Override
    public Mono<Long> countByStatut(StatutPharmacie statut) {
        return repository.countByStatut(statut.name());
    }
}
