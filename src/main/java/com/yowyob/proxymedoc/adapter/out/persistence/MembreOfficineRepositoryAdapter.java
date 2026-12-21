package com.yowyob.proxymedoc.adapter.out.persistence;

import java.time.LocalDateTime;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.MembreOfficineRepositoryPort;
import com.yowyob.proxymedoc.domain.model.MembreOfficine;
import com.yowyob.proxymedoc.domain.model.StatutMembre;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
class MembreOfficineRepositoryAdapter implements MembreOfficineRepositoryPort {

    /** Réponse de l'invité (date_reponse) ou retrait par le titulaire (retire_par, date_retrait). */
    private static final String CHANGER_STATUT = """
            UPDATE membre_officine
               SET statut = :nouveau,
                   utilisateur_id = COALESCE(:utilisateur, utilisateur_id),
                   date_reponse = CASE WHEN :retrait THEN date_reponse ELSE :date END,
                   retire_par = CASE WHEN :retrait THEN :retirePar ELSE retire_par END,
                   date_retrait = CASE WHEN :retrait THEN :date ELSE date_retrait END
             WHERE id = :id AND statut = :attendu
            """;

    private final MembreOfficineR2dbcRepository repository;
    private final DatabaseClient db;

    MembreOfficineRepositoryAdapter(MembreOfficineR2dbcRepository repository, DatabaseClient db) {
        this.repository = repository;
        this.db = db;
    }

    @Override
    public Mono<MembreOfficine> findById(Long id) {
        return repository.findById(id).cast(MembreOfficine.class);
    }

    @Override
    public Mono<MembreOfficine> save(MembreOfficine membre) {
        return repository.save(Entites.versEntite(membre, MembreOfficineEntity.class, MembreOfficineEntity::new))
                .cast(MembreOfficine.class);
    }

    @Override
    public Flux<MembreOfficine> enCoursDe(Long pharmacieId) {
        return repository.enCoursDe(pharmacieId).cast(MembreOfficine.class);
    }

    @Override
    public Mono<MembreOfficine> enCours(Long pharmacieId, String email) {
        return repository.enCours(pharmacieId, email).cast(MembreOfficine.class);
    }

    @Override
    public Flux<MembreOfficine> actifsDe(Long utilisateurId) {
        return repository.actifsDe(utilisateurId).cast(MembreOfficine.class);
    }

    @Override
    public Mono<MembreOfficine> actif(Long utilisateurId, Long pharmacieId) {
        return repository.actif(utilisateurId, pharmacieId).cast(MembreOfficine.class);
    }

    @Override
    public Flux<MembreOfficine> invitationsPour(Long utilisateurId, String email) {
        return repository.invitationsPour(utilisateurId, email == null ? "" : email).cast(MembreOfficine.class);
    }

    @Override
    public Flux<Long> utilisateursActifs(Long pharmacieId) {
        return repository.utilisateursActifs(pharmacieId);
    }

    @Override
    public Mono<Boolean> changerStatut(Long id, StatutMembre attendu, StatutMembre nouveau, Long utilisateurId,
                                       Long retirePar, LocalDateTime date) {
        boolean retrait = nouveau == StatutMembre.RETIRE || nouveau == StatutMembre.ANNULE;
        DatabaseClient.GenericExecuteSpec spec = db.sql(CHANGER_STATUT)
                .bind("id", id)
                .bind("attendu", attendu.name())
                .bind("nouveau", nouveau.name())
                .bind("retrait", retrait)
                .bind("date", date);
        spec = utilisateurId == null ? spec.bindNull("utilisateur", Long.class) : spec.bind("utilisateur", utilisateurId);
        spec = retirePar == null ? spec.bindNull("retirePar", Long.class) : spec.bind("retirePar", retirePar);
        return spec.fetch().rowsUpdated().map(n -> n > 0);
    }
}
