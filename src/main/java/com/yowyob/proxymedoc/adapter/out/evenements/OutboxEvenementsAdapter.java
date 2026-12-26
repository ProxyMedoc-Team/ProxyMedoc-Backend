package com.yowyob.proxymedoc.adapter.out.evenements;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Comparator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import com.yowyob.proxymedoc.application.port.out.EvenementsSortantsPort;
import com.yowyob.proxymedoc.domain.model.evenement.Evenement;
import com.yowyob.proxymedoc.domain.model.evenement.EvenementSortant;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;

/**
 * Outbox (NOT-01) sur la table {@code evenement_sortant}. La publication est une simple insertion,
 * exécutée dans la transaction réactive de l'appelant si elle existe : l'événement est validé ou
 * annulé avec l'action. La distribution le relit ensuite ({@link EvenementsSortantsPort}).
 */
@Component
class OutboxEvenementsAdapter implements EvenementsPort, EvenementsSortantsPort {

    private static final Logger LOGGER = LoggerFactory.getLogger(OutboxEvenementsAdapter.class);

    private static final String INSERER = """
            INSERT INTO evenement_sortant (type, charge, cree_le, prochain_essai)
            VALUES (:type, CAST(:charge AS jsonb), :maintenant, :maintenant)
            """;

    /**
     * Réservation atomique d'un lot : SKIP LOCKED écarte les lignes qu'un autre distributeur est en
     * train de réserver, et le bail (prochain_essai repoussé) les écarte ensuite jusqu'à la fin du
     * traitement.
     */
    private static final String RESERVER = """
            UPDATE evenement_sortant e
               SET prochain_essai = :finBail, tentatives = e.tentatives + 1
             WHERE e.id IN (SELECT id FROM evenement_sortant
                             WHERE traite_le IS NULL AND echoue_le IS NULL AND prochain_essai <= :maintenant
                             ORDER BY id
                             LIMIT :lot
                             FOR UPDATE SKIP LOCKED)
            RETURNING e.id, e.type, CAST(e.charge AS text) AS charge, e.tentatives
            """;

    private final DatabaseClient db;
    private final JsonMapper json;

    OutboxEvenementsAdapter(DatabaseClient db, JsonMapper json) {
        this.db = db;
        this.json = json;
    }

    @Override
    public Mono<Void> publier(Evenement evenement) {
        return Mono.defer(() -> {
            String type = Evenements.type(evenement);
            if (Evenements.classe(type) == null) {
                return Mono.error(new IllegalArgumentException(
                        "Événement « " + type + " » absent de Evenements.TYPES : il ne pourrait pas être relu"));
            }
            return db.sql(INSERER)
                    .bind("type", type)
                    .bind("charge", json.writeValueAsString(evenement))
                    .bind("maintenant", LocalDateTime.now())
                    .then();
        });
    }

    @Override
    public Flux<EvenementSortant> reserver(int lot, Duration bail) {
        LocalDateTime maintenant = LocalDateTime.now();
        return db.sql(RESERVER)
                .bind("maintenant", maintenant)
                .bind("finBail", maintenant.plus(bail))
                .bind("lot", lot)
                .map((row, meta) -> lire(row.get("id", Long.class), row.get("type", String.class),
                        row.get("charge", String.class), row.get("tentatives", Integer.class)))
                .all()
                // RETURNING ne garantit pas l'ordre : les plus anciens d'abord.
                .sort(Comparator.comparing(EvenementSortant::id));
    }

    @Override
    public Mono<Void> marquerTraite(Long id) {
        return db.sql("UPDATE evenement_sortant SET traite_le = :maintenant, derniere_erreur = NULL WHERE id = :id")
                .bind("maintenant", LocalDateTime.now())
                .bind("id", id)
                .then();
    }

    @Override
    public Mono<Void> reporter(Long id, LocalDateTime prochainEssai, String erreur) {
        return db.sql("UPDATE evenement_sortant SET prochain_essai = :prochain, derniere_erreur = :erreur WHERE id = :id")
                .bind("prochain", prochainEssai)
                .bind("erreur", erreur)
                .bind("id", id)
                .then();
    }

    @Override
    public Mono<Void> abandonner(Long id, String erreur) {
        return db.sql("UPDATE evenement_sortant SET echoue_le = :maintenant, derniere_erreur = :erreur WHERE id = :id")
                .bind("maintenant", LocalDateTime.now())
                .bind("erreur", erreur)
                .bind("id", id)
                .then();
    }

    /** Une charge illisible donne un événement {@code null} : le distributeur l'abandonne. */
    EvenementSortant lire(Long id, String type, String charge, Integer tentatives) {
        int precedentes = tentatives == null ? 0 : Math.max(tentatives - 1, 0);
        Class<? extends Evenement> classe = Evenements.classe(type);
        Evenement evenement = null;
        if (classe != null) {
            try {
                evenement = json.readValue(charge, classe);
            } catch (RuntimeException e) {
                LOGGER.error("Charge illisible pour l'événement n°{} ({})", id, type, e);
            }
        }
        return new EvenementSortant(id, type, evenement, precedentes);
    }
}
