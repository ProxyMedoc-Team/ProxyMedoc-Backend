package com.yowyob.proxymedoc.adapter.out.persistence;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.application.port.out.HabilitationRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Habilitation;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.StatutHabilitation;
import com.yowyob.proxymedoc.domain.model.TypeHabilitation;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
class HabilitationRepositoryAdapter implements HabilitationRepositoryPort {

    private static final String CHANGER_STATUT = """
            UPDATE habilitation
               SET statut = :nouveau, motif = :motif, decide_par = :auteur, date_decision = :date,
                   date_expiration = COALESCE(:expiration, date_expiration)
             WHERE id = :id AND statut = :attendu
            """;

    private final HabilitationR2dbcRepository repository;
    private final DatabaseClient db;

    HabilitationRepositoryAdapter(HabilitationR2dbcRepository repository, DatabaseClient db) {
        this.repository = repository;
        this.db = db;
    }

    @Override
    public Mono<Habilitation> findById(Long id) {
        return repository.findById(id).cast(Habilitation.class);
    }

    @Override
    public Mono<Habilitation> save(Habilitation habilitation) {
        return repository.save(Entites.versEntite(habilitation, HabilitationEntity.class, HabilitationEntity::new))
                .cast(Habilitation.class);
    }

    @Override
    public Flux<Habilitation> parUtilisateur(Long utilisateurId) {
        return repository.parUtilisateur(utilisateurId).cast(Habilitation.class);
    }

    @Override
    public Mono<Habilitation> enCours(Long utilisateurId, TypeHabilitation type) {
        return repository.enCours(utilisateurId, type.name()).cast(Habilitation.class);
    }

    @Override
    public Mono<Page<Habilitation>> parStatut(StatutHabilitation statut, LocalDate jour, Pagination p) {
        Mono<Long> total = statut == null ? repository.count() : repository.compterParStatut(statut.name(), jour);
        Mono<List<Habilitation>> contenu = (statut == null
                ? (p.inverse(true) ? repository.pageInverse(p.taille(), p.decalage()) : repository.page(p.taille(), p.decalage()))
                : (p.inverse(false) ? repository.pageParStatutInverse(statut.name(), jour, p.taille(), p.decalage()) : repository.pageParStatut(statut.name(), jour, p.taille(), p.decalage())))
                .cast(Habilitation.class)
                .collectList();
        return Mono.zip(contenu, total).map(t -> new Page<>(t.getT1(), p.page(), p.taille(), t.getT2()));
    }

    @Override
    public Mono<Boolean> changerStatut(Long id, StatutHabilitation attendu, StatutHabilitation nouveau, String motif,
                                       LocalDate dateExpiration, Long auteurId, LocalDateTime date) {
        DatabaseClient.GenericExecuteSpec spec = db.sql(CHANGER_STATUT)
                .bind("id", id)
                .bind("attendu", attendu.name())
                .bind("nouveau", nouveau.name())
                .bind("date", date);
        spec = motif == null ? spec.bindNull("motif", String.class) : spec.bind("motif", motif);
        spec = dateExpiration == null ? spec.bindNull("expiration", LocalDate.class) : spec.bind("expiration", dateExpiration);
        spec = auteurId == null ? spec.bindNull("auteur", Long.class) : spec.bind("auteur", auteurId);
        return spec.fetch().rowsUpdated().map(n -> n > 0);
    }
}
