package com.yowyob.proxymedoc.adapter.in.web;

import static com.yowyob.proxymedoc.adapter.in.web.Listes.TRI_DATE;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.Tri;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.CorrespondancesUseCase;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsUseCase;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsUseCase.LigneDemandee;
import com.yowyob.proxymedoc.domain.model.EtatPrescription;
import com.yowyob.proxymedoc.domain.model.OrigineOrdonnance;
import reactor.core.publisher.Mono;

/**
 * Bloc 3 — ordonnances numériques (ORD) et partages (PAR). Chaque changement d'état est une action
 * dédiée. Les commandes acceptent la {@code version} lue : si l'ordonnance a changé entre-temps,
 * réponse 409 avec le code CONFLIT_VERSION.
 */
@RestController
@RequestMapping("/api/prescriptions")
public class PrescriptionController {

    private final PrescriptionsUseCase prescriptions;
    private final CorrespondancesUseCase correspondances;
    private final UtilisateurCourant courant;

    public PrescriptionController(PrescriptionsUseCase prescriptions, CorrespondancesUseCase correspondances,
                                  UtilisateurCourant courant) {
        this.prescriptions = prescriptions;
        this.correspondances = correspondances;
        this.courant = courant;
    }

    /** Patient désigné par son identifiant ou son email. */
    public record CreationRequest(Long patientId, String patientEmail) {
    }

    public record LigneRequest(
            @NotNull(message = "Le médicament (referentielId) est requis") Long referentielId,
            @NotBlank(message = "La posologie est requise") @Size(max = 500) String posologie,
            @Size(max = 100) String duree,
            @NotNull(message = "La quantité est requise") Integer quantite,
            @NotBlank(message = "L'unité est requise") @Size(max = 30) String unite) {

        LigneDemandee versDemande() {
            return new LigneDemandee(referentielId, posologie, duree, quantite, unite);
        }
    }

    public record LignesRequest(Long version,
                                @NotEmpty(message = "L'ordonnance doit contenir au moins une ligne")
                                List<@Valid LigneRequest> lignes) {
    }

    public record EmissionRequest(Long version, LocalDate dateExpiration) {
    }

    public record AnnulationRequest(Long version,
                                    @NotBlank(message = "Le motif est requis") @Size(max = 500) String motif) {
    }

    public record RemplacementRequest(Long version) {
    }

    public record PartageRequest(@NotNull(message = "L'officine destinataire est requise") Long pharmacieId) {
    }

    /** ORD-01 : brouillon (médecin). */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<Map<String, Object>> creer(@RequestBody CreationRequest r) {
        return courant.requis()
                .flatMap(u -> prescriptions.creer(u, r.patientId(), r.patientEmail()))
                .map(Payloads::prescription);
    }

    /** ORD-01 : remplace toutes les lignes du brouillon. */
    @PutMapping("/{id}/lignes")
    public Mono<Map<String, Object>> lignes(@PathVariable UUID id, @Valid @RequestBody LignesRequest r) {
        List<LigneDemandee> lignes = r.lignes().stream().map(LigneRequest::versDemande).toList();
        return courant.requis()
                .flatMap(u -> prescriptions.remplacerLignes(id, u, r.version(), lignes))
                .map(Payloads::prescription);
    }

    /** ORD-01 : supprime un brouillon. */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Mono<Void> supprimer(@PathVariable UUID id) {
        return courant.requis().flatMap(u -> prescriptions.supprimer(id, u));
    }

    /** ORD-02 : émission (médecin habilité). */
    @PostMapping("/{id}/emettre")
    public Mono<Map<String, Object>> emettre(@PathVariable UUID id,
                                             @RequestBody(required = false) EmissionRequest r) {
        EmissionRequest corps = r != null ? r : new EmissionRequest(null, null);
        return courant.requis()
                .flatMap(u -> prescriptions.emettre(id, u, corps.version(), corps.dateExpiration()))
                .map(Payloads::prescription);
    }

    /**
     * ORD-03 : selon l'acteur ; {@code statut} filtre sur l'état affiché, {@code origine}
     * (ELECTRONIQUE ou NUMERISEE) sur la provenance.
     */
    @GetMapping
    public Mono<Map<String, Object>> lister(@RequestParam(required = false) String statut,
                                            @RequestParam(required = false) String origine,
                                            @RequestParam(required = false) Integer page,
                                            @RequestParam(required = false) Integer taille,
                                            @RequestParam(required = false) String tri) {
        Pagination pagination = Pagination.de(page, taille, Tri.lire(tri, TRI_DATE, null));
        EtatPrescription etat = enumeration(EtatPrescription.class, statut, "Statut");
        OrigineOrdonnance provenance = enumeration(OrigineOrdonnance.class, origine, "Origine");
        return courant.requis()
                .flatMap(u -> prescriptions.lister(u, etat, provenance, pagination))
                .map(p -> Payloads.page(p, Payloads::prescription));
    }

    /** ORD-03 : avec le reliquat par ligne. */
    @GetMapping("/{id}")
    public Mono<Map<String, Object>> une(@PathVariable UUID id) {
        return courant.requis().flatMap(u -> prescriptions.obtenir(id, u)).map(Payloads::prescription);
    }

    /**
     * Pour l'officine à qui l'ordonnance est transmise : l'offre de son catalogue qui correspond à
     * chaque ligne (même dénomination, dosage et forme normalisés), ou {@code offre: null}.
     */
    @GetMapping("/{id}/correspondances")
    public Mono<List<Map<String, Object>>> correspondances(@PathVariable UUID id) {
        return courant.requis()
                .flatMap(u -> correspondances.correspondances(id, u))
                .map(liste -> liste.stream().map(Payloads::correspondance).toList());
    }

    /** ORD-04 : annule le reliquat (médecin auteur). */
    @PostMapping("/{id}/annuler")
    public Mono<Map<String, Object>> annuler(@PathVariable UUID id, @Valid @RequestBody AnnulationRequest r) {
        return courant.requis()
                .flatMap(u -> prescriptions.annuler(id, u, r.version(), r.motif()))
                .map(Payloads::prescription);
    }

    /**
     * ORD-05 : corrige une ordonnance émise, avant toute délivrance (médecin auteur). L'ancienne
     * passe à REMPLACEE ; la réponse est le nouveau brouillon lié, qui reprend ses lignes.
     */
    @PostMapping("/{id}/remplacer")
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<Map<String, Object>> remplacer(@PathVariable UUID id,
                                               @RequestBody(required = false) RemplacementRequest r) {
        Long version = r != null ? r.version() : null;
        return courant.requis()
                .flatMap(u -> prescriptions.remplacer(id, u, version))
                .map(Payloads::prescription);
    }

    /** PAR-01 : transmettre à une officine (patient). */
    @PostMapping("/{id}/partages")
    public Mono<Map<String, Object>> partager(@PathVariable UUID id, @Valid @RequestBody PartageRequest r) {
        return courant.requis()
                .flatMap(u -> prescriptions.partager(id, u, r.pharmacieId()))
                .map(Payloads::prescription);
    }

    /** PAR-02 : révoquer le partage actif (patient). */
    @DeleteMapping("/{id}/partages/actif")
    public Mono<Map<String, Object>> revoquer(@PathVariable UUID id) {
        return courant.requis()
                .flatMap(u -> prescriptions.revoquerPartage(id, u))
                .map(Payloads::prescription);
    }

    /** PAR-02 : transférer vers une autre officine, en une seule opération (patient). */
    @PostMapping("/{id}/partages/transferer")
    public Mono<Map<String, Object>> transferer(@PathVariable UUID id, @Valid @RequestBody PartageRequest r) {
        return courant.requis()
                .flatMap(u -> prescriptions.transfererPartage(id, u, r.pharmacieId()))
                .map(Payloads::prescription);
    }

    private static <E extends Enum<E>> E enumeration(Class<E> type, String valeur, String nom) {
        if (valeur == null || valeur.isBlank()) {
            return null;
        }
        try {
            return Enum.valueOf(type, valeur.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(nom + " invalide : " + valeur);
        }
    }
}
