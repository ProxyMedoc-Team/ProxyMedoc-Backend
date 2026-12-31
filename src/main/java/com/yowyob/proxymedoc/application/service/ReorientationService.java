package com.yowyob.proxymedoc.application.service;

import java.time.LocalDate;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.yowyob.proxymedoc.application.port.in.CorrespondancesUseCase;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsUseCase;
import com.yowyob.proxymedoc.application.port.out.*;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.*;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** RES-06 : nouvelle demande dans une autre officine, avec transfert de l'ordonnance. */
@Service
public class ReorientationService {

    private final ReservationRepositoryPort reservations;
    private final LigneReservationRepositoryPort lignes;
    private final MedicamentRepositoryPort medicaments;
    private final PrescriptionRepositoryPort prescriptions;
    private final CorrespondancesUseCase correspondances;
    private final PrescriptionsUseCase ordonnances;
    private final CreationReservationService creation;
    private final HistoriqueReservationPort historique;
    private final org.springframework.r2dbc.core.DatabaseClient db;

    public ReorientationService(ReservationRepositoryPort reservations, LigneReservationRepositoryPort lignes,
            MedicamentRepositoryPort medicaments, PrescriptionRepositoryPort prescriptions,
            CorrespondancesUseCase correspondances, @Lazy PrescriptionsUseCase ordonnances,
            CreationReservationService creation, HistoriqueReservationPort historique,
            org.springframework.r2dbc.core.DatabaseClient db) {
        this.reservations = reservations;
        this.lignes = lignes;
        this.medicaments = medicaments;
        this.prescriptions = prescriptions;
        this.correspondances = correspondances;
        this.ordonnances = ordonnances;
        this.creation = creation;
        this.historique = historique;
        this.db = db;
    }


    private static final String MARQUE = "Réorientée";

    /** Verrouille l'ancienne réservation : deux demandes simultanées ne passent pas toutes les deux. */
    private Mono<Boolean> dejaReorientee(Long id) {
        return db.sql("SELECT id FROM reservation WHERE id = :id FOR UPDATE")
                .bind("id", id)
                .fetch().all()
                .then(historique.parReservation(id).any(e -> MARQUE.equals(e.motif())));
    }

    @Transactional
    public Mono<Reservation> reorienter(Long id, Utilisateur patient, Long pharmacieId, LocalDate dateLimite) {
        return reservations.findById(id)
                .filter(r -> patient.getId().equals(r.getPatientId()))
                .switchIfEmpty(Mono.error(new IntrouvableException("Réservation introuvable")))
                .flatMap(ancienne -> {
                    StatutReservation s = ancienne.getStatut();
                    if (s != StatutReservation.REFUSEE && s != StatutReservation.ANNULEE
                            && s != StatutReservation.EXPIREE) {
                        return Mono.error(new TransitionInterditeException(
                                "Seule une réservation refusée, annulée ou expirée peut être réorientée"));
                    }
                    if (pharmacieId == null || pharmacieId.equals(ancienne.getPharmacieId())) {
                        return Mono.error(new IllegalArgumentException("Choisissez une autre officine"));
                    }
                    Mono<Void> transfert = ancienne.getPrescriptionId() == null ? Mono.empty()
                            : ordonnances.transfererPartage(ancienne.getPrescriptionId(), patient, pharmacieId).then();
                    Mono<Reservation> nouvelle = transfert
                            .then(lignes.parReservation(id)
                                    .concatMap(l -> equivalent(ancienne, l, pharmacieId))
                                    .collectList())
                            .flatMap(demandees -> creation.creer(patient, new DemandeReservation(pharmacieId,
                                    demandees, dateLimite == null ? LocalDate.now().plusDays(7) : dateLimite,
                                    ancienne.getPrescriptionId())));
                    return dejaReorientee(id).flatMap(deja -> deja
                            ? Mono.error(new TransitionInterditeException("Cette réservation a déjà été réorientée"))
                            : nouvelle.flatMap(r -> historique.ajouter(new HistoriqueReservationPort.Etape(
                                            id, s, s, patient.getId(), MARQUE, null))
                                    .thenReturn(r)));
                });
    }

    /** Le même médicament dans la nouvelle officine. */
    private Mono<DemandeReservation.Ligne> equivalent(Reservation ancienne, LigneReservation l, Long pharmacieId) {
        Mono<Long> medicament;
        if (l.getLignePrescriptionId() == null) {
            medicament = medicaments.findById(l.getMedicamentId())
                    .flatMap(voulu -> medicaments.findByPharmacieId(pharmacieId)
                            .filter(m -> CleProduit.de(voulu).equals(CleProduit.de(m)))
                            .next())
                    .map(Medicament::getId);
        } else {
            medicament = prescriptions.findLignes(ancienne.getPrescriptionId())
                    .filter(lp -> lp.getId().equals(l.getLignePrescriptionId()))
                    .next()
                    .flatMap(lp -> correspondances.offreCorrespondante(pharmacieId, lp))
                    .map(o -> o.medicament().getId());
        }
        return medicament
                .switchIfEmpty(Mono.error(new IllegalArgumentException(
                        "Cette officine ne propose pas tous les médicaments demandés")))
                .map(m -> new DemandeReservation.Ligne(m, l.getQuantite(), l.getLignePrescriptionId()));
    }
}
