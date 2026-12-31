package com.yowyob.proxymedoc.application.service;

import java.util.Optional;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.reactive.TransactionalOperator;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import reactor.core.publisher.Mono;

/** TEC-01 : l'action est annulée si la version lue par le client n'est plus la bonne (409). */
@Component
public class ControleVersion {

    private final DatabaseClient db;
    private final TransactionalOperator transaction;

    public ControleVersion(DatabaseClient db, TransactionalOperator transaction) {
        this.db = db;
        this.transaction = transaction;
    }

    public <T> Mono<T> avec(Long id, Long version, Mono<T> action) {
        if (version == null) {
            return Mono.error(new IllegalArgumentException("La version est requise"));
        }
        // La version est comparée APRÈS l'action : les contrôles d'accès (404) passent d'abord,
        // et la transaction annule tout si elle ne correspond pas.
        return db.sql("SELECT version FROM reservation WHERE id = :id FOR UPDATE")
                .bind("id", id)
                .map((row, meta) -> ((Number) row.get("version")).longValue())
                .one()
                .defaultIfEmpty(-1L)
                .flatMap(actuelle -> action.map(Optional::of)
                        .defaultIfEmpty(Optional.empty())
                        .flatMap(resultat -> actuelle.equals(version)
                                ? Mono.justOrEmpty(resultat)
                                : Mono.<T>error(new TransitionInterditeException(
                                        "La réservation a changé : relisez-la puis réessayez"))))
                .as(transaction::transactional);
    }
}
