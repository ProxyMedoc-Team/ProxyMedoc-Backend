package com.yowyob.proxymedoc.application.service;

import java.security.SecureRandom;
import java.time.LocalDate;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.yowyob.proxymedoc.application.port.in.ReservationsUseCase;
import com.yowyob.proxymedoc.application.port.out.HistoriqueReservationPort;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.model.StatutReservation;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/** RES-02 : accepter (date et code de retrait) ou refuser (motif). */
@Service
public class DecisionReservationService {

    private static final SecureRandom ALEA = new SecureRandom();
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final ReservationsUseCase reservations;
    private final HistoriqueReservationPort historique;
    private final DatabaseClient db;

    public DecisionReservationService(ReservationsUseCase reservations, HistoriqueReservationPort historique,
                                      DatabaseClient db) {
        this.reservations = reservations;
        this.historique = historique;
        this.db = db;
    }

    @Transactional
    public Mono<LocalDate> accepter(Long id, Utilisateur officine, LocalDate dateRetrait) {
        return reservations.changerStatut(id, officine, StatutReservation.VALIDE, null).flatMap(d -> {
            LocalDate limite = d.reservation().getDateExpiration();
            LocalDate date = dateRetrait == null ? limite : dateRetrait;
            if (date.isBefore(LocalDate.now()) || date.isAfter(limite)) {
                return Mono.error(new IllegalArgumentException(
                        "La date de retrait doit être comprise entre aujourd'hui et " + limite));
            }
            return db.sql("UPDATE reservation SET code_retrait = :code, date_retrait = :date WHERE id = :id")
                    .bind("code", nouveauCode())
                    .bind("date", date)
                    .bind("id", id)
                    .then()
                    .then(tracer(id, officine, StatutReservation.EN_ATTENTE, StatutReservation.VALIDE, null))
                    .thenReturn(date);
        });
    }

    @Transactional
    public Mono<Void> refuser(Long id, Utilisateur officine, String motif) {
        if (motif == null || motif.isBlank()) {
            return Mono.error(new IllegalArgumentException("Le motif du refus est requis"));
        }
        return statutActuel(id).flatMap(ancien -> reservations
                .changerStatut(id, officine, StatutReservation.REFUSEE, motif)
                .flatMap(d -> tracer(id, officine, ancien, StatutReservation.REFUSEE, motif)));
    }

    /** RES-03 : VALIDE → EN_PREPARATION → PRETE. */
    @Transactional
    public Mono<Void> avancer(Long id, Utilisateur officine, StatutReservation nouveau) {
        StatutReservation ancien = nouveau == StatutReservation.PRETE
                ? StatutReservation.EN_PREPARATION : StatutReservation.VALIDE;
        return reservations.changerStatut(id, officine, nouveau, null)
                .flatMap(d -> tracer(id, officine, ancien, nouveau, null));
    }

    /** Le code n'est donné qu'au patient de la réservation. */
    public Mono<String> code(Long id, Utilisateur patient) {
        return db.sql("SELECT code_retrait FROM reservation WHERE id = :id AND patient_id = :patient "
                        + "AND statut IN ('VALIDE', 'EN_PREPARATION', 'PRETE') AND code_retrait IS NOT NULL")
                .bind("id", id)
                .bind("patient", patient.getId())
                .map((row, meta) -> row.get("code_retrait", String.class))
                .one()
                .switchIfEmpty(Mono.error(new IntrouvableException("Aucun code de retrait")));
    }

    private Mono<StatutReservation> statutActuel(Long id) {
        return db.sql("SELECT statut FROM reservation WHERE id = :id")
                .bind("id", id)
                .map((row, meta) -> StatutReservation.valueOf(row.get("statut", String.class)))
                .one()
                .switchIfEmpty(Mono.error(new IntrouvableException("Réservation introuvable")));
    }

    private Mono<Void> tracer(Long id, Utilisateur auteur, StatutReservation ancien, StatutReservation nouveau,
                              String motif) {
        return historique.ajouter(new HistoriqueReservationPort.Etape(
                id, ancien, nouveau, auteur.getId(), motif, null));
    }

    private static String nouveauCode() {
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            code.append(ALPHABET.charAt(ALEA.nextInt(ALPHABET.length())));
        }
        return code.toString();
    }
}
