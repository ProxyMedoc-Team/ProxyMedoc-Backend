package com.yowyob.proxymedoc.application.service;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.yowyob.proxymedoc.application.port.in.AbonneEvenements;
import com.yowyob.proxymedoc.application.port.in.ReservationsUseCase;
import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import com.yowyob.proxymedoc.application.port.out.HistoriqueReservationPort;
import com.yowyob.proxymedoc.application.port.out.ReservationRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.model.PrescriptionCloturee;
import com.yowyob.proxymedoc.domain.model.StatutReservation;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.model.evenement.EvenementSortant;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.ReservationChangee;
import reactor.core.publisher.Mono;

/** RES-05 et ORD-04 : annulation par le patient, ou parce que l'ordonnance est close. */
@Service
public class AnnulationReservationService implements AbonneEvenements {

    private static final String OUVERTES = "('EN_ATTENTE', 'VALIDE', 'EN_PREPARATION', 'PRETE')";

    private final AuditMetier audit;
    private final ReservationsUseCase reservations;
    private final ReservationRepositoryPort depot;
    private final HistoriqueReservationPort historique;
    private final LiberationLignes liberation;
    private final EvenementsPort evenements;
    private final DatabaseClient db;

    public AnnulationReservationService(ReservationsUseCase reservations, ReservationRepositoryPort depot,
            HistoriqueReservationPort historique, LiberationLignes liberation, EvenementsPort evenements,
            DatabaseClient db, AuditMetier audit) {
        this.audit = audit;
        this.reservations = reservations;
        this.depot = depot;
        this.historique = historique;
        this.liberation = liberation;
        this.evenements = evenements;
        this.db = db;
    }

    @Transactional
    public Mono<Void> annuler(Long id, Utilisateur patient) {
        if (!patient.estPatient()) {
            return Mono.error(new AccesRefuseException("Réservé au patient"));
        }
        return reservations.changerStatut(id, patient, StatutReservation.ANNULEE, null)
                .flatMap(d -> historique.ajouter(new HistoriqueReservationPort.Etape(
                        id, null, StatutReservation.ANNULEE, patient.getId(), null, null)));
    }

    /** Rejouable : une réservation déjà fermée n'est pas libérée une seconde fois. */
    @Override
    @Transactional
    public Mono<Void> recevoir(EvenementSortant sortant) {
        if (!(sortant.evenement() instanceof PrescriptionCloturee close)) {
            return Mono.empty();
        }
        return db.sql("SELECT id FROM reservation WHERE prescription_id = :p AND statut IN " + OUVERTES)
                .bind("p", close.prescriptionId())
                .map((row, meta) -> row.get("id", Long.class))
                .all()
                .concatMap(this::fermer)
                .then();
    }

    private Mono<Void> fermer(Long id) {
        return db.sql("UPDATE reservation SET statut = 'ANNULEE', version = COALESCE(version, 0) + 1 "
                        + "WHERE id = :id AND statut IN " + OUVERTES)
                .bind("id", id)
                .fetch().rowsUpdated()
                .filter(n -> n > 0)
                .flatMap(n -> depot.findById(id))
                .flatMap(r -> liberation.liberer(r)
                        .then(historique.ajouter(new HistoriqueReservationPort.Etape(
                                id, null, StatutReservation.ANNULEE, null, "Ordonnance close", null)))
                        .then(audit.enregistrerSysteme("OFFICINE", r.getPharmacieId(), "RESERVATION", id,
                                "RESERVATION_ANNULEE_ORDONNANCE", null, "ANNULEE"))
                        .then(evenements.publier(new ReservationChangee(r.getId(), r.getPatientId(),
                                r.getPharmacieId(), StatutReservation.ANNULEE, r.getDateExpiration()))));
    }
}
