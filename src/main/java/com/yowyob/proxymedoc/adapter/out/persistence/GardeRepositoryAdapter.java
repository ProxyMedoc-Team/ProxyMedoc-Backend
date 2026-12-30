package com.yowyob.proxymedoc.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.GardeRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Garde;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.StatutGarde;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
class GardeRepositoryAdapter implements GardeRepositoryPort {

    private static final String CHANGER_STATUT = """
            UPDATE garde SET statut = :nouveau, motif_rejet = :motif, decide_par = :auteur, date_decision = :date
             WHERE id = :id AND statut = :attendu
            """;

    private final GardeR2dbcRepository repository;
    private final DatabaseClient db;

    GardeRepositoryAdapter(GardeR2dbcRepository repository, DatabaseClient db) {
        this.repository = repository;
        this.db = db;
    }

    @Override
    public Mono<Garde> findById(Long id) {
        return repository.findById(id).cast(Garde.class);
    }

    @Override
    public Mono<Garde> save(Garde garde) {
        return repository.save(Entites.versEntite(garde, GardeEntity.class, GardeEntity::new)).cast(Garde.class);
    }

    @Override
    public Flux<Garde> parPharmacie(Long pharmacieId) {
        return repository.findByPharmacieIdOrderByDebutDesc(pharmacieId).cast(Garde.class);
    }

    @Override
    public Mono<Page<Garde>> parStatut(StatutGarde statut, Pagination p) {
        Mono<Long> total = statut == null ? repository.count() : repository.compterParStatut(statut.name());
        Mono<List<Garde>> contenu = (statut == null
                ? (p.inverse(true) ? repository.pageInverse(p.taille(), p.decalage()) : repository.page(p.taille(), p.decalage()))
                : (p.inverse(true) ? repository.pageParStatutInverse(statut.name(), p.taille(), p.decalage()) : repository.pageParStatut(statut.name(), p.taille(), p.decalage())))
                .cast(Garde.class)
                .collectList();
        return Mono.zip(contenu, total).map(t -> new Page<>(t.getT1(), p.page(), p.taille(), t.getT2()));
    }

    @Override
    public Flux<Garde> chevauchant(StatutGarde statut, LocalDateTime debut, LocalDateTime fin) {
        return repository.chevauchant(statut.name(), debut, fin).cast(Garde.class);
    }

    @Override
    public Mono<Boolean> changerStatut(Long id, StatutGarde attendu, StatutGarde nouveau, String motif, Long auteurId,
                                       LocalDateTime date) {
        DatabaseClient.GenericExecuteSpec spec = db.sql(CHANGER_STATUT)
                .bind("id", id)
                .bind("attendu", attendu.name())
                .bind("nouveau", nouveau.name())
                .bind("date", date);
        spec = motif == null ? spec.bindNull("motif", String.class) : spec.bind("motif", motif);
        spec = auteurId == null ? spec.bindNull("auteur", Long.class) : spec.bind("auteur", auteurId);
        return spec.fetch().rowsUpdated().map(n -> n > 0);
    }
}
