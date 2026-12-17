package com.yowyob.proxymedoc.adapter.out.persistence;

import java.util.UUID;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.EngagementRepositoryPort;
import reactor.core.publisher.Mono;

/**
 * Mises à jour conditionnelles atomiques, évaluées par PostgreSQL : deux officines qui engagent en
 * même temps la même ligne ne peuvent pas dépasser la quantité prescrite (invariant I2). Les
 * opérations s'exécutent dans la transaction de l'appelant (bloc Réservation).
 */
@Repository
class EngagementRepositoryAdapter implements EngagementRepositoryPort {

    private final DatabaseClient db;

    EngagementRepositoryAdapter(DatabaseClient db) {
        this.db = db;
    }

    @Override
    public Mono<Boolean> engager(Long ligneId, Long pharmacieId, int quantite) {
        Mono<Long> ligne = db.sql("""
                        UPDATE ligne_prescription
                           SET quantite_engagee = quantite_engagee + :quantite
                         WHERE id = :ligneId
                           AND quantite_prescrite - quantite_engagee - quantite_delivree >= :quantite
                        """)
                .bind("quantite", quantite).bind("ligneId", ligneId)
                .fetch().rowsUpdated();
        Mono<Long> detail = db.sql("""
                        INSERT INTO engagement_ligne (ligne_id, pharmacie_id, quantite_engagee, quantite_delivree)
                        VALUES (:ligneId, :pharmacieId, :quantite, 0)
                        ON CONFLICT (ligne_id, pharmacie_id)
                        DO UPDATE SET quantite_engagee = engagement_ligne.quantite_engagee + EXCLUDED.quantite_engagee
                        """)
                .bind("ligneId", ligneId).bind("pharmacieId", pharmacieId).bind("quantite", quantite)
                .fetch().rowsUpdated();
        return ligne.flatMap(n -> n > 0 ? detail.thenReturn(true) : Mono.just(false));
    }

    @Override
    public Mono<Boolean> desengager(Long ligneId, Long pharmacieId, int quantite) {
        return deplacer(ligneId, pharmacieId, quantite, """
                        UPDATE engagement_ligne
                           SET quantite_engagee = quantite_engagee - :quantite
                         WHERE ligne_id = :ligneId AND pharmacie_id = :pharmacieId AND quantite_engagee >= :quantite
                        """, """
                        UPDATE ligne_prescription
                           SET quantite_engagee = quantite_engagee - :quantite
                         WHERE id = :ligneId
                        """);
    }

    @Override
    public Mono<Boolean> delivrer(Long ligneId, Long pharmacieId, int quantite) {
        return deplacer(ligneId, pharmacieId, quantite, """
                        UPDATE engagement_ligne
                           SET quantite_engagee = quantite_engagee - :quantite,
                               quantite_delivree = quantite_delivree + :quantite
                         WHERE ligne_id = :ligneId AND pharmacie_id = :pharmacieId AND quantite_engagee >= :quantite
                        """, """
                        UPDATE ligne_prescription
                           SET quantite_engagee = quantite_engagee - :quantite,
                               quantite_delivree = quantite_delivree + :quantite
                         WHERE id = :ligneId
                        """);
    }

    /** Met à jour le détail de l'officine (s'il a assez d'engagé), puis le total de la ligne. */
    private Mono<Boolean> deplacer(Long ligneId, Long pharmacieId, int quantite, String detail, String total) {
        return db.sql(detail)
                .bind("quantite", quantite).bind("ligneId", ligneId).bind("pharmacieId", pharmacieId)
                .fetch().rowsUpdated()
                .flatMap(n -> n == 0
                        ? Mono.just(false)
                        : db.sql(total).bind("quantite", quantite).bind("ligneId", ligneId)
                                .fetch().rowsUpdated().thenReturn(true));
    }

    @Override
    public Mono<Boolean> aDesEngagements(UUID prescriptionId, Long pharmacieId) {
        return db.sql("""
                        SELECT EXISTS (
                            SELECT 1 FROM engagement_ligne e
                              JOIN ligne_prescription l ON l.id = e.ligne_id
                             WHERE l.prescription_id = :prescriptionId
                               AND e.pharmacie_id = :pharmacieId
                               AND e.quantite_engagee > 0) AS engage
                        """)
                .bind("prescriptionId", prescriptionId).bind("pharmacieId", pharmacieId)
                .map(row -> Boolean.TRUE.equals(row.get("engage", Boolean.class)))
                .one();
    }
}
