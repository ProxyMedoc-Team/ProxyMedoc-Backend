package com.yowyob.proxymedoc.adapter.in.web;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.HorairesUseCase;
import com.yowyob.proxymedoc.application.port.in.HorairesUseCase.ExceptionDemandee;
import com.yowyob.proxymedoc.domain.model.PlageHoraire;
import reactor.core.publisher.Mono;

/** Bloc 2 — horaires (PHA-04) et gardes (PHA-03) de l'officine connectée. Heures du Cameroun. */
@RestController
@RequestMapping("/api/officine")
public class OfficineHorairesController {

    private final HorairesUseCase horaires;
    private final UtilisateurCourant courant;

    public OfficineHorairesController(HorairesUseCase horaires, UtilisateurCourant courant) {
        this.horaires = horaires;
        this.courant = courant;
    }

    /** jour : 1 = lundi … 7 = dimanche ; heures « HH:mm ». */
    public record PlageRequest(Integer jour, LocalTime ouverture, LocalTime fermeture) {
    }

    public record SemaineRequest(@NotNull(message = "plages est requis (liste vide = non renseigné)") List<PlageRequest> plages) {
    }

    public record ExceptionRequest(@NotNull(message = "La date est requise") LocalDate date, Boolean fermee,
                                   LocalTime ouverture, LocalTime fermeture, String libelle) {
    }

    /** « AAAA-MM-JJTHH:mm », heure du Cameroun. */
    public record GardeRequest(@NotNull(message = "Le début est requis") LocalDateTime debut,
                               @NotNull(message = "La fin est requise") LocalDateTime fin) {
    }

    @GetMapping("/horaires")
    public Mono<Map<String, Object>> mesHoraires() {
        return courant.requis().flatMap(horaires::mesHoraires).map(Payloads::horaires);
    }

    @PutMapping("/horaires")
    public Mono<Map<String, Object>> definirSemaine(@Valid @RequestBody SemaineRequest r) {
        List<PlageHoraire> plages = r.plages().stream()
                .map(p -> p == null ? null : PlageHoraire.de(null, p.jour(), p.ouverture(), p.fermeture()))
                .toList();
        return courant.requis().flatMap(u -> horaires.definirSemaine(u, plages)).map(Payloads::horaires);
    }

    /** Crée ou remplace l'exception d'un jour : {"date","fermee":true} ou {"date","ouverture","fermeture"}. */
    @PostMapping("/horaires/exceptions")
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<Map<String, Object>> definirException(@Valid @RequestBody ExceptionRequest r) {
        ExceptionDemandee d = new ExceptionDemandee(r.date(), Boolean.TRUE.equals(r.fermee()), r.ouverture(), r.fermeture(),
                r.libelle());
        return courant.requis().flatMap(u -> horaires.definirException(u, d)).map(Payloads::exception);
    }

    @DeleteMapping("/horaires/exceptions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Mono<Void> supprimerException(@PathVariable Long id) {
        return courant.requis().flatMap(u -> horaires.supprimerException(u, id));
    }

    /** PHA-03 : demande de garde, à valider par l'administration. */
    @PostMapping("/gardes")
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<Map<String, Object>> demanderGarde(@Valid @RequestBody GardeRequest r) {
        return courant.requis().flatMap(u -> horaires.demanderGarde(u, r.debut(), r.fin())).map(g -> Payloads.garde(g, null));
    }

    @GetMapping("/gardes")
    public Mono<List<Map<String, Object>>> mesGardes() {
        return courant.requis().flatMap(horaires::mesGardes)
                .map(l -> l.stream().map(g -> Payloads.garde(g, null)).toList());
    }

    @PostMapping("/gardes/{id}/annuler")
    public Mono<Map<String, Object>> annulerGarde(@PathVariable Long id) {
        return courant.requis().flatMap(u -> horaires.annulerGarde(u, id)).map(g -> Payloads.garde(g, null));
    }
}
