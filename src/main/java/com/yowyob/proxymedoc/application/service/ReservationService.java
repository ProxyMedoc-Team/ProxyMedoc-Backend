package com.yowyob.proxymedoc.application.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.reactive.TransactionalOperator;
import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import com.yowyob.proxymedoc.application.port.in.ReservationsUseCase;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.ReservationRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Reservation;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.StatutReservation;
import com.yowyob.proxymedoc.domain.model.Stock;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.ReservationChangee;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Service
public class ReservationService implements ReservationsUseCase {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReservationService.class);

    private final ReservationRepositoryPort reservations;
    private final MedicamentRepositoryPort medicaments;
    private final PharmacieRepositoryPort pharmacies;
    private final StockRepositoryPort stocks;
    private final UtilisateurRepositoryPort utilisateurs;
    private final EvenementsPort evenements;
    private final TransactionalOperator transaction;
    private final AuditMetier audit;

    private LiberationLignes liberation;

    @Autowired
    public void setLiberation(LiberationLignes liberation) {
        this.liberation = liberation;
    }

    @Autowired
    public ReservationService(ReservationRepositoryPort reservations, MedicamentRepositoryPort medicaments,
                              PharmacieRepositoryPort pharmacies, StockRepositoryPort stocks,
                              UtilisateurRepositoryPort utilisateurs, EvenementsPort evenements,
                              TransactionalOperator transaction, AuditMetier audit) {
        this.reservations = reservations;
        this.medicaments = medicaments;
        this.pharmacies = pharmacies;
        this.stocks = stocks;
        this.utilisateurs = utilisateurs;
        this.evenements = evenements;
        this.transaction = transaction;
        this.audit = audit;
    }

    @Override
    @Transactional
    public Mono<ReservationDetaillee> creer(Utilisateur patient, Long medicamentId, Long pharmacieId, Integer quantite,
                                            LocalDate dateExpiration) {
        if (patient == null || !patient.estPatient()) {
            return Mono.error(new AccesRefuseException("Réservé aux patients"));
        }
        Mono<Medicament> medicament = medicaments.findById(medicamentId);
        Mono<Pharmacie> pharmacie = pharmacies.findById(pharmacieId).filter(Pharmacie::estValidee);
        return Mono.zip(medicament, pharmacie)
                .switchIfEmpty(Mono.error(new IllegalArgumentException("Médicament ou pharmacie introuvable")))
                .flatMap(t -> stocks.findByMedicamentIdAndPharmacieId(medicamentId, pharmacieId)
                        // Bloc 2 : seules les offres réservables (visibles, délivrables) comptent, pour leur
                        // disponible (physique − bloqué).
                        .filter(Stock::estDisponible)
                        .map(Stock::disponible)
                        .defaultIfEmpty(0)
                        .flatMap(disponible -> {
                            Reservation reservation = Reservation.creer(patient.getId(), t.getT1(), pharmacieId,
                                    disponible, quantite, dateExpiration);
                            // Blocage atomique AVANT l'insertion : deux réservations simultanées ne
                            // peuvent pas promettre la même dernière boîte (R045).
                            return stocks.bloquer(medicamentId, pharmacieId, reservation.getQuantite())
                                    .flatMap(bloque -> bloque
                                            ? reservations.save(reservation)
                                                    .flatMap(saved -> creerLigne(saved).then(audit.enregistrer(patient, "OFFICINE", pharmacieId,
                                                                    "RESERVATION", saved.getId(), "RESERVATION_CREEE",
                                                                    null, saved.getStatut().name()))
                                                            .then(evenements.publier(changement(saved)))
                                                            .thenReturn(new ReservationDetaillee(saved,
                                                                    t.getT1().getDenomination(), t.getT2().getNom(),
                                                                    patient.nomAffiche())))
                                            : Mono.error(new IllegalArgumentException(
                                                    "Le stock a changé entre-temps : réessayez")));
                        }));
    }

    @Override
    public Flux<ReservationDetaillee> lister(Utilisateur user) {
        Flux<Reservation> liste;
        if (user == null) {
            liste = Flux.empty();
        } else if (user.estAdmin()) {
            liste = reservations.findAll();
        } else if (user.getRole() == Role.PHARMACIE && user.getPharmacieId() != null) {
            liste = reservations.findByPharmacieId(user.getPharmacieId());
        } else if (user.estPatient()) {
            liste = reservations.findByPatientId(user.getId());
        } else {
            liste = Flux.empty();
        }
        return liste.collectList().flatMapMany(this::detailler);
    }

    @Override
    @Transactional
    public Mono<ReservationDetaillee> changerStatut(Long id, Utilisateur user, StatutReservation statut, String motif) {
        return ControleAcces.exigerAcces(reservations.findById(id), user, (u, r) -> r.estVisiblePar(u),
                        "changer le statut d'une réservation", "Réservation")
                .flatMap(r -> {
                    StatutReservation ancien = r.getStatut();
                    r.changerStatut(user, statut, motif);
                    return reservations.save(r)
                            .flatMap(saved -> majStock(saved, ancien)
                                    .then(audit.enregistrer(user, "OFFICINE", saved.getPharmacieId(),
                                            "RESERVATION", saved.getId(), "RESERVATION_STATUT_MODIFIE",
                                            ancien.name(), saved.getStatut().name()))
                                    .then(evenements.publier(changement(saved)))
                                    .thenReturn(saved));
                })
                .flatMap(saved -> detailler(List.of(saved)).single());
    }

    /**
     * Répercute la transition sur le stock bloqué : REFUSEE ou ANNULEE libèrent les unités, RETIREE
     * les sort du stock physique. On se base sur l'ancien statut pour ne jamais agir deux fois
     * (double transition, rejeu).
     */
    private Mono<Void> majStock(Reservation r, StatutReservation ancien) {
        if (ancien == null || !Reservation.ACTIVES.contains(ancien)) {
            return Mono.empty();
        }
        return switch (r.getStatut()) {
            case REFUSEE, ANNULEE -> liberer(r);
            case RETIREE -> refuserSiLignes(r).then(stocks.consommer(r.getMedicamentId(), r.getPharmacieId(), quantite(r)))
                    .flatMap(consomme -> consomme
                            ? marquerRetiree(r)
                            : Mono.error(new IllegalStateException("Stock incohérent : les unités réservées "
                                    + "ne sont plus en stock pour la réservation n°" + r.getId())));
            default -> Mono.empty();
        };
    }

    private Mono<Void> creerLigne(Reservation r) {
        return liberation == null ? Mono.empty() : liberation.creerLigne(r);
    }

    private Mono<Void> marquerRetiree(Reservation r) {
        return liberation == null ? Mono.empty() : liberation.marquerRetiree(r);
    }

    private Mono<Void> tracerExpiration(Reservation r) {
        return liberation == null ? Mono.empty() : liberation.tracerExpiration(r);
    }

    private Mono<Void> liberer(Reservation r) {
        Mono<Void> ancienne = Mono.defer(() -> stocks.liberer(r.getMedicamentId(), r.getPharmacieId(), quantite(r)));
        if (liberation == null) {
            return ancienne;
        }
        return liberation.liberer(r).flatMap(fait -> fait ? Mono.<Void>empty() : ancienne);
    }

    /** Une réservation à lignes se délivre par RES-04, pas par l'ancienne route. */
    private Mono<Void> refuserSiLignes(Reservation r) {
        if (liberation == null) {
            return Mono.empty();
        }
        return liberation.exigeNouvelleRoute(r).flatMap(oui -> oui
                ? Mono.<Void>error(new com.yowyob.proxymedoc.domain.exception.TransitionInterditeException(
                        "Cette réservation doit être délivrée par la nouvelle route"))
                : Mono.<Void>empty());
    }

    private static int quantite(Reservation r) {
        return r.getQuantite() == null ? 0 : r.getQuantite();
    }

    /**
     * NOT-01 : événement publié dans la transaction de l'action ; le bloc 5 choisit qui prévenir,
     * avec un message neutre (ni médicament, ni quantité, ni motif de refus).
     */
    private static ReservationChangee changement(Reservation r) {
        return new ReservationChangee(r.getId(), r.getPatientId(), r.getPharmacieId(), r.getStatut(),
                r.getDateExpiration());
    }

    /**
     * Une transaction par réservation : un conflit (réservation modifiée entre-temps) n'annule pas
     * les autres expirations du lot ; il est journalisé et la réservation sera reprise au prochain passage.
     */
    @Override
    public Mono<Long> expirerEchues() {
        LocalDate aujourdHui = LocalDate.now();
        return reservations.findByStatutInAndDateExpirationBefore(Reservation.ACTIVES, aujourdHui)
                .filter(r -> r.expirerSiDepassee(aujourdHui))
                .concatMap(r -> {
                    StatutReservation ancien = r.getStatut();
                    return liberer(r)
                        .then(reservations.save(r))
                        .flatMap(saved -> tracerExpiration(saved).thenReturn(saved))
                        .flatMap(saved -> audit.enregistrerSysteme("OFFICINE", saved.getPharmacieId(),
                                        "RESERVATION", saved.getId(), "RESERVATION_EXPIREE", ancien.name(),
                                        saved.getStatut().name())
                                .then(evenements.publier(changement(saved))).thenReturn(saved))
                        .as(transaction::transactional)
                        .onErrorResume(e -> {
                            LOGGER.warn("Expiration de la réservation n°{} reportée : {}", r.getId(), e.getMessage());
                            return Mono.empty();
                        });
                })
                .count();
    }

    /** Ajoute les noms (médicament, pharmacie, patient) attendus par l'affichage. */
    private Flux<ReservationDetaillee> detailler(List<Reservation> liste) {
        if (liste.isEmpty()) {
            return Flux.empty();
        }
        return Mono.zip(
                        medicaments.findAllById(liste.stream().map(Reservation::getMedicamentId).filter(Objects::nonNull).distinct().toList())
                                .collectMap(Medicament::getId, Medicament::getDenomination),
                        pharmacies.findAllById(liste.stream().map(Reservation::getPharmacieId).filter(Objects::nonNull).distinct().toList())
                                .collectMap(Pharmacie::getId, Pharmacie::getNom),
                        utilisateurs.findAllById(liste.stream().map(Reservation::getPatientId).filter(Objects::nonNull).distinct().toList())
                                .collectMap(Utilisateur::getId, Utilisateur::nomAffiche))
                .flatMapMany(noms -> Flux.fromIterable(liste).map(r -> new ReservationDetaillee(r,
                        noms.getT1().get(r.getMedicamentId()), noms.getT2().get(r.getPharmacieId()),
                        noms.getT3().get(r.getPatientId()))));
    }
}
