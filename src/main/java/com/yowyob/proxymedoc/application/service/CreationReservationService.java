package com.yowyob.proxymedoc.application.service;

import java.time.LocalDate;
import org.springframework.stereotype.Service;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Lazy;
import org.springframework.transaction.annotation.Transactional;
import com.yowyob.proxymedoc.application.port.in.CorrespondancesUseCase;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsEngagementUseCase;
import com.yowyob.proxymedoc.application.port.out.*;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.model.*;import com.yowyob.proxymedoc.domain.model.evenement.Evenements.ReservationChangee;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** RES-01 : réservation de plusieurs médicaments, tout réussit ou rien. */
@Service
public class CreationReservationService {

    private final AuditMetier audit;
    private final ReservationRepositoryPort reservations;
    private final LigneReservationRepositoryPort lignes;
    private final HistoriqueReservationPort historique;
    private final MedicamentRepositoryPort medicaments;
    private final PharmacieRepositoryPort pharmacies;
    private final StockRepositoryPort stocks;
    private final PrescriptionRepositoryPort prescriptions;
    private final CorrespondancesUseCase correspondances;
    private final PrescriptionsEngagementUseCase engagement;
    private final EvenementsPort evenements;

    public CreationReservationService(ReservationRepositoryPort reservations, LigneReservationRepositoryPort lignes,
            HistoriqueReservationPort historique, MedicamentRepositoryPort medicaments,
            PharmacieRepositoryPort pharmacies, StockRepositoryPort stocks, PrescriptionRepositoryPort prescriptions,
            CorrespondancesUseCase correspondances, @Lazy  PrescriptionsEngagementUseCase engagement,
            EvenementsPort evenements, AuditMetier audit) {
        this.audit = audit;
        this.reservations = reservations;
        this.lignes = lignes;
        this.historique = historique;
        this.medicaments = medicaments;
        this.pharmacies = pharmacies;
        this.stocks = stocks;
        this.prescriptions = prescriptions;
        this.correspondances = correspondances;
        this.engagement = engagement;
        this.evenements = evenements;
    }

    @org.springframework.beans.factory.annotation.Autowired
    private LimiteBoites limite;

    private record Prete(DemandeReservation.Ligne demande, Medicament medicament, Stock stock) {
    }

    @Transactional
    public Mono<Reservation> creer(Utilisateur patient, DemandeReservation demande) {
        if (patient == null || !patient.estPatient()) {
            return Mono.error(new AccesRefuseException("Réservé aux patients"));
        }
        demande.verifier(LocalDate.now());
        return pharmacies.findById(demande.pharmacieId())
                .filter(Pharmacie::estValidee)
                .switchIfEmpty(Mono.error(new IllegalArgumentException("Pharmacie introuvable")))
                .then(verifierProprietaire(patient, demande))
                .then(Flux.fromIterable(demande.lignes())
                        .concatMap(l -> preparer(demande, l))
                        .collectList())
                .flatMap(pretes -> {
                    Prete premiere = pretes.get(0);
                    Reservation r = Reservation.creer(patient.getId(), premiere.medicament(), demande.pharmacieId(),
                            premiere.stock().disponible(), premiere.demande().quantite(), demande.dateLimite());
                    r.setPrescriptionId(demande.prescriptionId());
                    return reservations.save(r).flatMap(saved -> Flux.fromIterable(pretes)
                            .concatMap(p -> bloquer(saved, p))
                            .then(historique.ajouter(new HistoriqueReservationPort.Etape(
                                    saved.getId(), null, saved.getStatut(), patient.getId(), null, null)))
                            .then(audit.enregistrer(patient, "OFFICINE", saved.getPharmacieId(), "RESERVATION", saved.getId(),
                                    "RESERVATION_CREEE", null, saved.getStatut().name()))
                            .then(evenements.publier(new ReservationChangee(saved.getId(), saved.getPatientId(),
                                    saved.getPharmacieId(), saved.getStatut(), saved.getDateExpiration())))
                            .thenReturn(saved));
                });
    }

    /** L'ordonnance d'un autre patient est traitée comme introuvable. */
    private Mono<Void> verifierProprietaire(Utilisateur patient, DemandeReservation demande) {
        if (demande.prescriptionId() == null) {
            return Mono.empty();
        }
        return prescriptions.findById(demande.prescriptionId())
                .filter(p -> patient.getId().equals(p.getPatientId()))
                .switchIfEmpty(Mono.error(new IntrouvableException("Ordonnance introuvable")))
                .then();
    }

    private Mono<Prete> preparer(DemandeReservation demande, DemandeReservation.Ligne l) {
        return medicaments.findById(l.medicamentId())
                .zipWith(stocks.findByMedicamentIdAndPharmacieId(l.medicamentId(), demande.pharmacieId())
                        .filter(Stock::estDisponible))
                .filter(t -> t.getT2().disponible() >= l.quantite())
                .switchIfEmpty(Mono.error(new IllegalArgumentException("Médicament indisponible en quantité demandée")))
                .flatMap(t -> {
                    Prete prete = new Prete(l, t.getT1(), t.getT2());
                    if (l.lignePrescriptionId() == null) {
                        return Boolean.TRUE.equals(t.getT1().getExigeOrdonnance())
                                ? Mono.error(new IllegalArgumentException("Ce médicament exige une ordonnance"))
                                : Mono.just(prete);
                    }
                    if (demande.prescriptionId() == null) {
                        return Mono.error(new IllegalArgumentException("Ordonnance manquante"));
                    }
                    // La ligne d'ordonnance doit bien désigner ce médicament.
                    return prescriptions.findLignes(demande.prescriptionId())
                            .filter(lp -> lp.getId().equals(l.lignePrescriptionId()))
                            .next()
                            .flatMap(lp -> correspondances.offreCorrespondante(demande.pharmacieId(), lp))
                            .filter(o -> o.medicament().getId().equals(l.medicamentId()))
                            .switchIfEmpty(Mono.error(new IllegalArgumentException(
                                    "Ce médicament ne correspond pas à la ligne de l'ordonnance")))
                            .thenReturn(prete);
                });
    }

    private Mono<Void> bloquer(Reservation r, Prete p) {
        DemandeReservation.Ligne d = p.demande();
        LigneReservation ligne = LigneReservation.creer(d.medicamentId(), d.quantite(),
                p.stock().getPrixUnitaire(), d.lignePrescriptionId());
        ligne.setReservationId(r.getId());
        ligne.setUniteVente(p.stock().getUniteVente());
        return limite.verifier(r.getPatientId(), d.medicamentId(), d.quantite())
                .then(stocks.bloquer(d.medicamentId(), r.getPharmacieId(), d.quantite()))
                .filter(Boolean::booleanValue)
                .switchIfEmpty(Mono.error(new IllegalArgumentException("Le stock a changé entre-temps : réessayez")))
                .then(d.lignePrescriptionId() == null ? Mono.empty()
                        : engagement.engager(r.getPrescriptionId(), d.lignePrescriptionId(),
                                r.getPharmacieId(), d.quantite()).then())
                .then(lignes.save(ligne))
                .then();
    }
}
