package com.yowyob.proxymedoc.adapter.in.web;

import com.yowyob.proxymedoc.application.service.CreationReservationService;
import com.yowyob.proxymedoc.domain.model.DemandeReservation;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.ReservationsUseCase;
import com.yowyob.proxymedoc.domain.model.StatutReservation;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/reservations")
public class ReservationController {

    private final ReservationsUseCase reservations;
    private final UtilisateurCourant courant;

    private final CreationReservationService creation;

    public ReservationController(ReservationsUseCase reservations, UtilisateurCourant courant,
                                 CreationReservationService creation) {
        this.creation = creation;
        this.reservations = reservations;
        this.courant = courant;
    }

    /** Le patient est celui du jeton, jamais celui du corps de la requête. */
    public record ReservationRequest(
            @NotNull(message = "L'ID du médicament est requis") Long medicamentId,
            @NotNull(message = "L'ID de la pharmacie est requis") Long pharmacieId,
            @Min(value = 1, message = "La quantité doit être au moins 1")
            @Max(value = 100, message = "La quantité ne peut pas dépasser 100") Integer quantite,
            LocalDate dateExpiration) {
    }

    /** Patient : ses réservations. Pharmacien : celles reçues par sa pharmacie. Admin : toutes. */
    @GetMapping
    public Mono<List<Map<String, Object>>> lister() {
        return courant.requis().flatMap(u -> reservations.lister(u).map(Payloads::reservation).collectList());
    }

    public record DemandeRequest(Long pharmacieId, List<DemandeReservation.Ligne> lignes,
                                 LocalDate dateLimite, java.util.UUID prescriptionId) {
    }

    /** RES-01 : réserver plusieurs médicaments. */
    @PostMapping("/multiple")
    public Mono<Map<String, Object>> reserver(@RequestBody DemandeRequest r) {
        LocalDate limite = r.dateLimite() == null ? LocalDate.now().plusDays(7) : r.dateLimite();
        DemandeReservation demande = new DemandeReservation(r.pharmacieId(), r.lignes(), limite,
                r.prescriptionId());
        return courant.requis()
                .flatMap(u -> creation.creer(u, demande))
                .map(saved -> Map.<String, Object>of(
                        "id", saved.getId(),
                        "statut", saved.getStatut(),
                        "dateLimite", saved.getDateExpiration()));
    }

    @PostMapping
    public Mono<Map<String, Object>> creer(@Valid @RequestBody ReservationRequest r) {
        return courant.requis()
                .flatMap(u -> reservations.creer(u, r.medicamentId(), r.pharmacieId(), r.quantite(), r.dateExpiration()))
                .map(Payloads::reservation);
    }

    /** {"statut": "VALIDE|REFUSEE|RETIREE|ANNULEE", "motif": "..."} : pharmacie confirme, refuse ou enregistre le retrait ; patient annule. */
    @PatchMapping("/{id}/statut")
    public Mono<Map<String, Object>> changerStatut(@PathVariable Long id, @Valid @RequestBody StatutRequest requete) {
        StatutReservation statut = requete.en(StatutReservation.class);
        return courant.requis()
                .flatMap(u -> reservations.changerStatut(id, u, statut, requete.motif()))
                .map(Payloads::reservation);
    }
}
