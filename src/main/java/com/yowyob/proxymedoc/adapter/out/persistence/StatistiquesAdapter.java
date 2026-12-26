package com.yowyob.proxymedoc.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.StatistiquesRepositoryPort;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** ADM-01 : comptages par statut (requêtes fixes, aucun nom de table venu de l'extérieur). */
@Repository
class StatistiquesAdapter implements StatistiquesRepositoryPort {

    private final DatabaseClient db;

    StatistiquesAdapter(DatabaseClient db) {
        this.db = db;
    }

    @Override
    public Mono<Map<String, Long>> prescriptionsParStatut() {
        return parStatut("SELECT statut, COUNT(*) AS n FROM prescription WHERE statut <> 'BROUILLON' GROUP BY statut");
    }

    @Override
    public Mono<Map<String, Long>> ordonnancesPapierParStatut() {
        return parStatut("SELECT statut, COUNT(*) AS n FROM ordonnance GROUP BY statut");
    }

    @Override
    public Mono<Map<String, Long>> reservationsParStatut() {
        return parStatut("SELECT statut, COUNT(*) AS n FROM reservation GROUP BY statut");
    }

    @Override
    public Flux<RechercheBrute> recherchesDepuis(LocalDateTime depuis) {
        return db.sql("SELECT terme, utilisateur_id FROM recherche WHERE date_recherche > :depuis")
                .bind("depuis", depuis)
                .map((row, meta) -> new RechercheBrute(row.get("terme", String.class), row.get("utilisateur_id", Long.class)))
                .all();
    }

    private Mono<Map<String, Long>> parStatut(String sql) {
        return db.sql(sql)
                .map((row, meta) -> Map.entry(row.get("statut", String.class), row.get("n", Long.class)))
                .all()
                .collectMap(Map.Entry::getKey, Map.Entry::getValue, TreeMap::new);
    }
}
