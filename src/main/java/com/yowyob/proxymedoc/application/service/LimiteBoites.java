package com.yowyob.proxymedoc.application.service;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.domain.model.DemandeReservation;
import reactor.core.publisher.Mono;

/** Un patient ne peut pas bloquer plus de 3 boîtes d'un même médicament, toutes réservations confondues. */
@Component
public class LimiteBoites {

    private final DatabaseClient db;

    public LimiteBoites(DatabaseClient db) {
        this.db = db;
    }

    /** À appeler dans la transaction, avant d'enregistrer la ligne. */
    public Mono<Void> verifier(Long patientId, Long medicamentId, int quantite) {
        int max = DemandeReservation.QUANTITE_MAX_PAR_MEDICAMENT;
        // Le verrou sur le patient empêche deux demandes simultanées de passer toutes les deux.
        return db.sql("SELECT id FROM utilisateur WHERE id = :p FOR UPDATE")
                .bind("p", patientId)
                .fetch().all().then()
                .then(db.sql("""
                                SELECT COALESCE(SUM(l.quantite), 0) AS total
                                  FROM reservation r
                                  JOIN reservation_ligne l ON l.reservation_id = r.id
                                  JOIN medicament m ON m.id = l.medicament_id
                                  JOIN medicament v ON v.id = :m
                                 WHERE r.patient_id = :p
                                   AND r.statut IN ('EN_ATTENTE', 'VALIDE', 'EN_PREPARATION', 'PRETE')
                                   AND LOWER(TRIM(m.denomination)) = LOWER(TRIM(v.denomination))
                                   AND LOWER(COALESCE(m.dosage, '')) = LOWER(COALESCE(v.dosage, ''))
                                   AND LOWER(COALESCE(m.forme_galenique, '')) = LOWER(COALESCE(v.forme_galenique, ''))
                                """)
                        .bind("p", patientId)
                        .bind("m", medicamentId)
                        .map((row, meta) -> ((Number) row.get("total")).intValue())
                        .one())
                .flatMap(deja -> deja + quantite > max
                        ? Mono.<Void>error(new IllegalArgumentException("Limite de " + max
                                + " boîtes par médicament : vous en avez déjà " + deja + " en réservation"))
                        : Mono.<Void>empty());
    }
}
