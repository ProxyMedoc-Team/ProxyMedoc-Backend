package com.yowyob.proxymedoc.adapter.out.persistence;

import java.time.LocalDateTime;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.AnonymisationPort;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** CNF-02 : requêtes d'effacement, exécutées dans la transaction réactive de l'appelant. */
@Repository
class AnonymisationAdapter implements AnonymisationPort {

    private static final String[] REQUETES = {
            "DELETE FROM alerte_disponibilite WHERE patient_id = :patientId",
            "DELETE FROM notification WHERE destinataire_id = :patientId",
            "UPDATE recherche SET utilisateur_id = NULL WHERE utilisateur_id = :patientId",
            "UPDATE message_reservation SET texte = :efface WHERE auteur_id = :patientId",
            "UPDATE signalement SET message = :efface WHERE patient_id = :patientId",
    };

    private final DatabaseClient db;

    AnonymisationAdapter(DatabaseClient db) {
        this.db = db;
    }

    @Override
    public Mono<Void> effacerDonneesPatient(Long patientId, LocalDateTime maintenant) {
        return Flux.fromArray(REQUETES)
                .concatMap(sql -> {
                    DatabaseClient.GenericExecuteSpec spec = db.sql(sql).bind("patientId", patientId);
                    if (sql.contains(":efface")) {
                        spec = spec.bind("efface", TEXTE_EFFACE);
                    }
                    return spec.fetch().rowsUpdated();
                })
                .then();
    }
}
