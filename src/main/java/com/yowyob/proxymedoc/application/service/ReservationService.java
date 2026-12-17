package com.yowyob.proxymedoc.application.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.reactive.TransactionalOperator;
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
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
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
    private final Notificateur notificateur;
    private final TransactionalOperator transaction;

    public ReservationService(ReservationRepositoryPort reservations, MedicamentRepositoryPort medicaments,
                              PharmacieRepositoryPort pharmacies, StockRepositoryPort stocks,
                              UtilisateurRepositoryPort utilisateurs, Notificateur notificateur,
                              TransactionalOperator transaction) {
        this.reservations = reservations;
        this.medicaments = medicaments;
        this.pharmacies = pharmacies;
        this.stocks = stocks;
        this.utilisateurs = utilisateurs;
        this.notificateur = notificateur;
        this.transaction = transaction;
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
                                                    .flatMap(saved -> notificateur.notifierPharmacie(pharmacieId,
                                                                    TypeNotification.RESERVATION,
                                                                    "Nouvelle réservation n°" + saved.getId() + " : "
                                                                            + saved.getQuantite() + " × "
                                                                            + t.getT1().getDenomination()
                                                                            + " (jusqu'au " + saved.getDateExpiration() + ")")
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
        return reservations.findById(id)
                .filter(r -> r.estVisiblePar(user))
                .switchIfEmpty(Mono.error(new IntrouvableException("Réservation introuvable")))
                .flatMap(r -> {
                    StatutReservation ancien = r.getStatut();
                    r.changerStatut(user, statut, motif);
                    return reservations.save(r)
                            .flatMap(saved -> majStock(saved, ancien).thenReturn(saved));
                })
                .flatMap(saved -> detailler(List.of(saved)).single())
                .flatMap(d -> notifierChangement(d).thenReturn(d));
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
            case REFUSEE, ANNULEE -> stocks.liberer(r.getMedicamentId(), r.getPharmacieId(), quantite(r));
            case RETIREE -> stocks.consommer(r.getMedicamentId(), r.getPharmacieId(), quantite(r))
                    .flatMap(consomme -> consomme
                            ? Mono.<Void>empty()
                            : Mono.error(new IllegalStateException("Stock incohérent : les unités réservées "
                                    + "ne sont plus en stock pour la réservation n°" + r.getId())));
            default -> Mono.empty();
        };
    }

    private static int quantite(Reservation r) {
        return r.getQuantite() == null ? 0 : r.getQuantite();
    }

    private Mono<Void> notifierChangement(ReservationDetaillee d) {
        Reservation r = d.reservation();
        String med = d.medicamentNom() != null ? d.medicamentNom() : "votre médicament";
        String pharmacie = d.pharmacieNom() != null ? d.pharmacieNom() : "la pharmacie";
        return switch (r.getStatut()) {
            case VALIDE -> notificateur.notifier(r.getPatientId(), TypeNotification.RESERVATION,
                    "Votre réservation de " + med + " est confirmée par " + pharmacie + " (jusqu'au " + r.getDateExpiration() + ")");
            case REFUSEE -> notificateur.notifier(r.getPatientId(), TypeNotification.RESERVATION,
                    "Votre réservation de " + med + " a été refusée par " + pharmacie + " : " + r.getMotifRefus());
            case ANNULEE -> notificateur.notifierPharmacie(r.getPharmacieId(), TypeNotification.RESERVATION,
                    "La réservation n°" + r.getId() + " (" + med + ") a été annulée par le patient");
            default -> Mono.empty();
        };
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
                .concatMap(r -> stocks.liberer(r.getMedicamentId(), r.getPharmacieId(), quantite(r))
                        .then(reservations.save(r))
                        .as(transaction::transactional)
                        .onErrorResume(e -> {
                            LOGGER.warn("Expiration de la réservation n°{} reportée : {}", r.getId(), e.getMessage());
                            return Mono.empty();
                        }))
                .concatMap(r -> medicaments.findById(r.getMedicamentId())
                        .map(Medicament::getDenomination)
                        .defaultIfEmpty("votre médicament")
                        .flatMap(med -> notificateur.notifier(r.getPatientId(), TypeNotification.RESERVATION,
                                "Votre réservation de " + med + " a expiré le " + r.getDateExpiration()))
                        .thenReturn(r))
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
