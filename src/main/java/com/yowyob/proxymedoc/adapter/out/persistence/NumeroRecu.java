package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/** REG-02 : numéro unique par officine et par année, sûr même pour deux émissions simultanées. */
@Component
public class NumeroRecu {

    private final DatabaseClient db;

    public NumeroRecu(DatabaseClient db) {
        this.db = db;
    }

    /** À appeler dans la transaction qui enregistre le reçu. */
    public Mono<String> suivant(Long pharmacieId, int annee) {
        return db.sql("INSERT INTO recu_compteur (pharmacie_id, annee, dernier) VALUES (:p, :a, 1) "
                        + "ON CONFLICT (pharmacie_id, annee) DO UPDATE SET dernier = recu_compteur.dernier + 1 "
                        + "RETURNING dernier")
                .bind("p", pharmacieId)
                .bind("a", annee)
                .map((row, meta) -> row.get("dernier", Integer.class))
                .one()
                .map(n -> String.format("REC-%d-%d-%06d", pharmacieId, annee, n));
    }
}
