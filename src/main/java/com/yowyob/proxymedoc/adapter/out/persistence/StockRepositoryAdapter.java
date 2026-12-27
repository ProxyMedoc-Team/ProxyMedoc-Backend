package com.yowyob.proxymedoc.adapter.out.persistence;

import java.util.Collection;

import java.time.LocalDateTime;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Stock;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
class StockRepositoryAdapter implements StockRepositoryPort {

    /**
     * Le SELECT … FOR UPDATE verrouille la ligne et donne l'ancien physique ; l'UPDATE n'a lieu que
     * si le nouveau physique reste ≥ bloqué (donc ≥ 0). Deux mouvements simultanés passent l'un
     * après l'autre, chacun sur la valeur laissée par le précédent.
     */
    private static final String MOUVEMENT = """
            WITH o AS (SELECT id, quantite_disponible AS ancien FROM stock WHERE id = :id FOR UPDATE)
            UPDATE stock s
               SET quantite_disponible = COALESCE(:cible, o.ancien + :delta), maj_le = :maintenant, date_maj = :jour,
                   version = s.version + 1
              FROM o
             WHERE s.id = o.id
               AND COALESCE(:cible, o.ancien + :delta) >= s.quantite_bloquee
               AND COALESCE(:cible, o.ancien + :delta) >= 0
            RETURNING o.ancien AS avant, s.quantite_disponible AS apres, s.quantite_bloquee AS bloque, s.seuil_alerte AS seuil
            """;

    private final StockR2dbcRepository repository;
    private final DatabaseClient db;

    StockRepositoryAdapter(StockR2dbcRepository repository, DatabaseClient db) {
        this.repository = repository;
        this.db = db;
    }

    @Override
    public Mono<Stock> findById(Long id) {
        return repository.findById(id).cast(Stock.class);
    }

    @Override
    public Mono<Stock> save(Stock objet) {
        return repository.save(Entites.versEntite(objet, StockEntity.class, StockEntity::new))
                // Les quantités ne sont pas écrites : on relit la ligne pour rendre l'état réel.
                .flatMap(saved -> repository.findById(saved.getId()))
                .cast(Stock.class);
    }

    @Override
    public Mono<Stock> findByMedicamentIdAndPharmacieId(Long medicamentId, Long pharmacieId) {
        return repository.findByMedicamentIdAndPharmacieId(medicamentId, pharmacieId).cast(Stock.class);
    }

    @Override
    public Flux<Stock> findByPharmacieId(Long pharmacieId) {
        return repository.findByPharmacieId(pharmacieId).cast(Stock.class);
    }

    @Override
    public Flux<Stock> findReservables() {
        return repository.findReservables().cast(Stock.class);
    }

    @Override
    public Flux<Stock> findReservablesValideesParDenominations(Collection<String> denominations) {
        return denominations == null || denominations.isEmpty() ? Flux.empty()
                : repository.findReservablesValideesParDenominations(denominations).cast(Stock.class);
    }

    @Override
    public Mono<EtatMouvement> appliquerMouvement(Long stockId, Integer delta, Integer cible) {
        LocalDateTime maintenant = LocalDateTime.now();
        DatabaseClient.GenericExecuteSpec spec = db.sql(MOUVEMENT)
                .bind("id", stockId)
                .bind("maintenant", maintenant)
                .bind("jour", maintenant.toLocalDate());
        spec = cible == null ? spec.bindNull("cible", Integer.class) : spec.bind("cible", cible);
        spec = spec.bind("delta", delta == null ? 0 : delta);
        return spec.map((row, meta) -> new EtatMouvement(
                        entier(row.get("avant", Integer.class)), entier(row.get("apres", Integer.class)),
                        entier(row.get("bloque", Integer.class)), entier(row.get("seuil", Integer.class))))
                .one();
    }

    @Override
    public Mono<Boolean> bloquer(Long medicamentId, Long pharmacieId, int quantite) {
        // Mise à jour conditionnelle atomique : deux réservations simultanées ne peuvent pas
        // réserver la même dernière boîte. La condition est évaluée par PostgreSQL, pas en Java.
        return db.sql("""
                        UPDATE stock
                           SET quantite_bloquee = quantite_bloquee + :quantite,
                               date_maj = CURRENT_DATE,
                               version = version + 1
                         WHERE medicament_id = :medicamentId
                           AND pharmacie_id = :pharmacieId
                           AND quantite_disponible - quantite_bloquee >= :quantite
                           AND active AND publiee AND delivrable
                        """)
                .bind("quantite", quantite)
                .bind("medicamentId", medicamentId)
                .bind("pharmacieId", pharmacieId)
                .fetch().rowsUpdated()
                .map(affectees -> affectees > 0);
    }

    @Override
    public Mono<Void> liberer(Long medicamentId, Long pharmacieId, int quantite) {
        return db.sql("""
                        UPDATE stock
                           SET quantite_bloquee = GREATEST(quantite_bloquee - :quantite, 0),
                               date_maj = CURRENT_DATE,
                               version = version + 1
                         WHERE medicament_id = :medicamentId
                           AND pharmacie_id = :pharmacieId
                        """)
                .bind("quantite", quantite)
                .bind("medicamentId", medicamentId)
                .bind("pharmacieId", pharmacieId)
                .fetch().rowsUpdated()
                .then();
    }

    @Override
    public Mono<Boolean> consommer(Long medicamentId, Long pharmacieId, int quantite) {
        return db.sql("""
                        UPDATE stock
                           SET quantite_disponible = quantite_disponible - :quantite,
                               quantite_bloquee = quantite_bloquee - :quantite,
                               date_maj = CURRENT_DATE,
                               version = version + 1
                         WHERE medicament_id = :medicamentId
                           AND pharmacie_id = :pharmacieId
                           AND quantite_bloquee >= :quantite
                           AND quantite_disponible >= :quantite
                        """)
                .bind("quantite", quantite)
                .bind("medicamentId", medicamentId)
                .bind("pharmacieId", pharmacieId)
                .fetch().rowsUpdated()
                .map(affectees -> affectees > 0);
    }

    private static int entier(Integer v) {
        return v == null ? 0 : v;
    }
}
