package com.yowyob.proxymedoc.adapter.out.persistence;

import java.time.LocalDateTime;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.HistoriqueReservationPort;
import com.yowyob.proxymedoc.domain.model.StatutReservation;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
class HistoriqueReservationAdapter implements HistoriqueReservationPort {

    private final DatabaseClient db;

    HistoriqueReservationAdapter(DatabaseClient db) {
        this.db = db;
    }

    @Override
    public Mono<Void> ajouter(Etape e) {
        DatabaseClient.GenericExecuteSpec requete = db.sql("""
                        INSERT INTO reservation_historique
                            (reservation_id, ancien_statut, nouveau_statut, auteur_id, motif)
                        VALUES (:reservation, :ancien, :nouveau, :auteur, :motif)
                        """)
                .bind("reservation", e.reservationId())
                .bind("nouveau", e.nouveau().name());
        requete = lier(requete, "ancien", e.ancien() == null ? null : e.ancien().name(), String.class);
        requete = lier(requete, "auteur", e.auteurId(), Long.class);
        requete = lier(requete, "motif", e.motif(), String.class);
        return requete.then();
    }

    @Override
    public Flux<Etape> parReservation(Long reservationId) {
        return db.sql("SELECT * FROM reservation_historique WHERE reservation_id = :id ORDER BY id")
                .bind("id", reservationId)
                .map((row, meta) -> {
                    String ancien = row.get("ancien_statut", String.class);
                    return new Etape(reservationId,
                            ancien == null ? null : StatutReservation.valueOf(ancien),
                            StatutReservation.valueOf(row.get("nouveau_statut", String.class)),
                            row.get("auteur_id", Long.class),
                            row.get("motif", String.class),
                            row.get("cree_le", LocalDateTime.class));
                })
                .all();
    }

    private static DatabaseClient.GenericExecuteSpec lier(DatabaseClient.GenericExecuteSpec requete,
                                                          String nom, Object valeur, Class<?> type) {
        return valeur == null ? requete.bindNull(nom, type) : requete.bind(nom, valeur);
    }
}
