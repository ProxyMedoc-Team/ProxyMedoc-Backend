package com.yowyob.proxymedoc.application.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsEngagementUseCase;
import com.yowyob.proxymedoc.application.port.out.*;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.*;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.ReservationChangee;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** RES-04, REG-01, REG-02 : délivrer, encaisser et émettre le reçu, tout ou rien. */
@Service
public class DelivranceService {

    public record Demande(Long version, String codeRetrait, ModeReglement mode, String reference,
                          List<Quantite> lignes) {
    }

    /** Délivrance partielle : quantité remise pour un médicament. */
    public record Quantite(Long medicamentId, int quantite) {
    }

    private record Remise(LigneReservation ligne, int quantite, RecuRepositoryPort.Ligne recu) {
    }

    private final AuditMetier audit;
    private final ReservationRepositoryPort reservations;
    private final LigneReservationRepositoryPort lignes;
    private final HistoriqueReservationPort historique;
    private final MedicamentRepositoryPort medicaments;
    private final PharmacieRepositoryPort pharmacies;
    private final StockRepositoryPort stocks;
    private final PrescriptionRepositoryPort prescriptions;
    private final PrescriptionsEngagementUseCase engagement;
    private final HabilitationPort habilitations;
    private final RecuRepositoryPort recus;
    private final EvenementsPort evenements;
    private final DatabaseClient db;

    public DelivranceService(ReservationRepositoryPort reservations, LigneReservationRepositoryPort lignes,
            HistoriqueReservationPort historique, MedicamentRepositoryPort medicaments,
            PharmacieRepositoryPort pharmacies, StockRepositoryPort stocks, PrescriptionRepositoryPort prescriptions,
            @Lazy PrescriptionsEngagementUseCase engagement, @Lazy HabilitationPort habilitations,
            RecuRepositoryPort recus, EvenementsPort evenements, DatabaseClient db, AuditMetier audit) {
        this.audit = audit;
        this.reservations = reservations;
        this.lignes = lignes;
        this.historique = historique;
        this.medicaments = medicaments;
        this.pharmacies = pharmacies;
        this.stocks = stocks;
        this.prescriptions = prescriptions;
        this.engagement = engagement;
        this.habilitations = habilitations;
        this.recus = recus;
        this.evenements = evenements;
        this.db = db;
    }

    @Transactional
    public Mono<String> delivrer(Long id, Utilisateur titulaire, Demande demande) {
        return habilitations.estPharmacienHabilite(titulaire)
                .filter(Boolean::booleanValue)
                .switchIfEmpty(Mono.error(new AccesRefuseException("Seul un pharmacien titulaire habilité délivre")))
                .then(reservations.findById(id))
                .filter(r -> r.estDeLaPharmacieDe(titulaire))
                .switchIfEmpty(Mono.error(new IntrouvableException("Réservation introuvable")))
                .flatMap(r -> verrouiller(r, demande.codeRetrait())
                        .then(lignes.parReservation(id).collectList())
                        .flatMap(liste -> remettre(r, titulaire, demande, liste)));
    }

    /** Verrouille la réservation : une seule action gagne. */
    private Mono<Void> verrouiller(Reservation r, String code) {
        return db.sql("SELECT statut, code_retrait, expire_le FROM reservation WHERE id = :id FOR UPDATE")
                .bind("id", r.getId())
                .map((row, meta) -> List.of(row.get("statut", String.class),
                        String.valueOf(row.get("code_retrait", String.class)),
                        String.valueOf(row.get("expire_le", LocalDateTime.class))))
                .one()
                .flatMap(etat -> {
                    if (!"PRETE".equals(etat.get(0))) {
                        return Mono.error(new TransitionInterditeException("La réservation n'est pas prête"));
                    }
                    if (r.getDateExpiration() != null && r.getDateExpiration().isBefore(LocalDate.now())) {
                        return Mono.error(new TransitionInterditeException("La réservation a expiré"));
                    }
                    if (!"null".equals(etat.get(2)) && LocalDateTime.parse(etat.get(2)).isBefore(LocalDateTime.now())) {
                        return Mono.error(new TransitionInterditeException("Le délai de retrait de 2 heures est dépassé"));
                    }
                    if (code == null || !etat.get(1).equalsIgnoreCase(code.trim())) {
                        return Mono.error(new IllegalArgumentException("Code de retrait incorrect"));
                    }
                    return Mono.empty();
                });
    }

    private Mono<String> remettre(Reservation r, Utilisateur titulaire, Demande demande,
                                  List<LigneReservation> liste) {
        if (liste.isEmpty()) {
            return Mono.error(new TransitionInterditeException("Réservation sans ligne"));
        }
        if (demande.lignes() != null) {
            if (demande.lignes().stream().anyMatch(q -> q == null || q.medicamentId() == null)) {
                return Mono.error(new IllegalArgumentException("Le médicament est requis"));
            }
            if (demande.lignes().stream().map(Quantite::medicamentId).distinct().count() != demande.lignes().size()) {
                return Mono.error(new IllegalArgumentException("Un médicament ne doit apparaître qu'une fois"));
            }
        }
        Map<Long, Integer> demandees = demande.lignes() == null ? Map.of()
                : demande.lignes().stream().collect(Collectors.toMap(Quantite::medicamentId, Quantite::quantite));
        if (demandees.keySet().stream()
                .anyMatch(m -> liste.stream().noneMatch(l -> l.getMedicamentId().equals(m)))) {
            return Mono.error(new IllegalArgumentException("Médicament absent de la réservation"));
        }
        boolean tout = demandees.isEmpty();
        int total = liste.stream()
                .mapToInt(l -> tout ? l.getQuantite() : demandees.getOrDefault(l.getMedicamentId(), 0))
                .sum();
        if (total <= 0) {
            return Mono.error(new IllegalArgumentException("Rien à délivrer"));
        }
        return Flux.fromIterable(liste)
                .concatMap(l -> ligne(r, titulaire,
                        l, tout ? l.getQuantite() : demandees.getOrDefault(l.getMedicamentId(), 0)))
                .collectList()
                .flatMap(remises -> conclure(r, titulaire, demande, remises));
    }

    private Mono<Remise> ligne(Reservation r, Utilisateur titulaire, LigneReservation l, int q) {
        if (q < 0 || q > l.getQuantite()) {
            return Mono.error(new IllegalArgumentException("Quantité délivrée invalide"));
        }
        int reste = l.getQuantite() - q;
        Long medicament = l.getMedicamentId();
        Long pharmacie = r.getPharmacieId();
        Long ligneOrdonnance = l.getLignePrescriptionId();

        Mono<Void> liberation = reste == 0 ? Mono.empty()
                : stocks.liberer(medicament, pharmacie, reste).then(ligneOrdonnance == null ? Mono.empty()
                        : engagement.desengager(r.getPrescriptionId(), ligneOrdonnance, pharmacie, reste));
        if (q == 0) {
            return liberation.then(Mono.empty());
        }
        l.delivrer(q);
        Mono<Void> sortie = stocks.consommer(medicament, pharmacie, q)
                .filter(Boolean::booleanValue)
                .switchIfEmpty(Mono.error(new TransitionInterditeException("Stock insuffisant")))
                .then(mouvement(r, titulaire, medicament, q));
        Mono<Void> ordonnance = ligneOrdonnance == null ? Mono.empty()
                : engagement.delivrer(r.getPrescriptionId(), ligneOrdonnance, pharmacie, q);
        return liberation.then(sortie).then(ordonnance).then(lignes.save(l))
                .then(medicaments.findById(medicament))
                .zipWith(stocks.findByMedicamentIdAndPharmacieId(medicament, pharmacie))
                .map(t -> {
                    Integer prix = l.getPrixUnitaire() != null ? l.getPrixUnitaire() : t.getT2().getPrixUnitaire();
                    String unite = l.getUniteVente() != null ? l.getUniteVente() : t.getT2().getUniteVente();
                    return new Remise(l, q,
                            new RecuRepositoryPort.Ligne(t.getT1().getDenomination(), unite, q, prix));
                });
    }

    private Mono<Void> mouvement(Reservation r, Utilisateur auteur, Long medicament, int q) {
        return db.sql("""
                        INSERT INTO stock_mouvement (stock_id, medicament_id, pharmacie_id, type, quantite,
                            physique_avant, physique_apres, motif, auteur_id, date_mouvement)
                        SELECT id, medicament_id, pharmacie_id, 'SORTIE', -CAST(:q AS INTEGER),
                            quantite_disponible + CAST(:q AS INTEGER), quantite_disponible, :motif, :auteur, :date
                          FROM stock WHERE medicament_id = :m AND pharmacie_id = :p
                        """)
                .bind("q", q)
                .bind("motif", "Délivrance de la réservation " + r.getId())
                .bind("auteur", auteur.getId())
                .bind("date", LocalDateTime.now())
                .bind("m", medicament)
                .bind("p", r.getPharmacieId())
                .then();
    }

    private Mono<String> conclure(Reservation r, Utilisateur titulaire, Demande demande, List<Remise> remises) {
        long montant = remises.stream()
                .mapToLong(x -> (long) x.quantite() * x.recu().prixUnitaire()).sum();
        Reglement reglement = new Reglement(montant, demande.mode(), demande.reference(),
                titulaire.getId(), LocalDateTime.now());
        Mono<String> code = r.getPrescriptionId() == null ? Mono.just("")
                : prescriptions.findById(r.getPrescriptionId()).map(Prescription::getCode).defaultIfEmpty("");

        return db.sql("UPDATE reservation SET statut = 'RETIREE', code_retrait = NULL, "
                        + "version = COALESCE(version, 0) + 1 WHERE id = :id")
                .bind("id", r.getId())
                .then()
                .then(Mono.zip(pharmacies.findById(r.getPharmacieId()), code))
                .flatMap(t -> recus.emettre(new RecuRepositoryPort.Nouveau(r.getId(), r.getPharmacieId(),
                        t.getT1().getNom(), r.getPatientId(), t.getT2().isEmpty() ? null : t.getT2(), reglement,
                        remises.stream().map(Remise::recu).toList())))
                .flatMap(numero -> historique.ajouter(new HistoriqueReservationPort.Etape(r.getId(),
                                StatutReservation.PRETE, StatutReservation.RETIREE, titulaire.getId(), null, null))
                        .then(audit.enregistrer(titulaire, "OFFICINE", r.getPharmacieId(), "RESERVATION", r.getId(),
                                "RESERVATION_DELIVREE", "PRETE", "RETIREE"))
                        .then(audit.enregistrer(titulaire, "OFFICINE", r.getPharmacieId(), "RESERVATION", r.getId(),
                                "RECU_EMIS", null, "EMIS"))
                        .then(evenements.publier(new ReservationChangee(r.getId(), r.getPatientId(),
                                r.getPharmacieId(), StatutReservation.RETIREE, r.getDateExpiration())))
                        .thenReturn(numero));
    }
}
