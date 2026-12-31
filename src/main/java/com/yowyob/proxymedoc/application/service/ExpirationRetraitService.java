package com.yowyob.proxymedoc.application.service;

import java.time.LocalDateTime;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.reactive.TransactionalOperator;
import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import com.yowyob.proxymedoc.application.port.out.HistoriqueReservationPort;
import com.yowyob.proxymedoc.application.port.out.ReservationRepositoryPort;
import com.yowyob.proxymedoc.domain.model.StatutReservation;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.ReservationChangee;
import reactor.core.publisher.Mono;

/** RES-05 : une réservation prête et non retirée après 2 heures est annulée (EXPIREE). */
@Service
public class ExpirationRetraitService {

    public static final int DELAI_HEURES = 2;

    private final ReservationRepositoryPort reservations;
    private final LiberationLignes liberation;
    private final HistoriqueReservationPort historique;
    private final AuditMetier audit;
    private final EvenementsPort evenements;
    private final DatabaseClient db;
    private final TransactionalOperator transaction;

    public ExpirationRetraitService(ReservationRepositoryPort reservations, LiberationLignes liberation,
            HistoriqueReservationPort historique, AuditMetier audit, EvenementsPort evenements,
            DatabaseClient db, TransactionalOperator transaction) {
        this.reservations = reservations;
        this.liberation = liberation;
        this.historique = historique;
        this.audit = audit;
        this.evenements = evenements;
        this.db = db;
        this.transaction = transaction;
    }

    /** Démarre le délai des réservations devenues prêtes, puis expire celles qui l'ont dépassé. */
    public Mono<Long> expirer() {
        return db.sql("UPDATE reservation SET expire_le = :limite WHERE statut = 'PRETE' AND expire_le IS NULL")
                .bind("limite", LocalDateTime.now().plusHours(DELAI_HEURES))
                .then()
                .thenMany(db.sql("SELECT id FROM reservation WHERE statut = 'PRETE' AND expire_le < :maintenant")
                        .bind("maintenant", LocalDateTime.now())
                        .map((row, meta) -> row.get("id", Long.class))
                        .all())
                .concatMap(id -> expirerUne(id).as(transaction::transactional))
                .count();
    }

    private Mono<Long> expirerUne(Long id) {
        return db.sql("UPDATE reservation SET statut = 'EXPIREE', version = COALESCE(version, 0) + 1 "
                        + "WHERE id = :id AND statut = 'PRETE'")
                .bind("id", id)
                .fetch().rowsUpdated()
                .filter(n -> n > 0)
                .flatMap(n -> reservations.findById(id))
                .flatMap(r -> liberation.liberer(r)
                        .then(historique.ajouter(new HistoriqueReservationPort.Etape(id, StatutReservation.PRETE,
                                StatutReservation.EXPIREE, null, "Non retirée sous 2 heures", null)))
                        .then(audit.enregistrerSysteme("OFFICINE", r.getPharmacieId(), "RESERVATION", id,
                                "RESERVATION_EXPIREE", "PRETE", "EXPIREE"))
                        .then(evenements.publier(new ReservationChangee(r.getId(), r.getPatientId(),
                                r.getPharmacieId(), StatutReservation.EXPIREE, r.getDateExpiration())))
                        .thenReturn(id));
    }
}
