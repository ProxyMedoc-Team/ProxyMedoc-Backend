package com.yowyob.proxymedoc.adapter.in.web;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.adapter.in.web.PrescriptionController.LigneRequest;
import com.yowyob.proxymedoc.application.port.in.OrdonnancesUseCase;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsUseCase;
import com.yowyob.proxymedoc.domain.model.ResultatVerification;
import com.yowyob.proxymedoc.domain.model.StatutOrdonnance;
import reactor.core.publisher.Mono;

/**
 * Ordonnances papier (bloc 3, PAP-01 à PAP-03). Nouvelles routes : {@code /api/ordonnances-papier}.
 * Les anciennes routes {@code /api/ordonnances} restent servies tant que le frontend n'est pas passé
 * aux nouvelles.
 */
@RestController
@RequestMapping({"/api/ordonnances-papier", "/api/ordonnances"})
public class OrdonnanceController {

    private final OrdonnancesUseCase ordonnances;
    private final PrescriptionsUseCase prescriptions;
    private final UtilisateurCourant courant;

    public OrdonnanceController(OrdonnancesUseCase ordonnances, PrescriptionsUseCase prescriptions,
                                UtilisateurCourant courant) {
        this.ordonnances = ordonnances;
        this.prescriptions = prescriptions;
        this.courant = courant;
    }

    /**
     * Multipart : champ « pharmacieId » + fichier « fichier » (PDF, JPG ou PNG, 5 Mo max ; 413 si trop
     * gros, 415 si le type est refusé). Les métadonnées des photos sont retirées.
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Mono<Map<String, Object>> envoyer(ServerWebExchange exchange) {
        return exchange.getMultipartData().flatMap(parts -> {
            Long pharmacieId;
            try {
                pharmacieId = Long.valueOf(String.valueOf(Multipart.texte(parts, "pharmacieId")).trim());
            } catch (NumberFormatException e) {
                return Mono.error(new IllegalArgumentException("La pharmacie destinataire est requise"));
            }
            return Multipart.fichier(parts, "fichier")
                    .flatMap(f -> courant.requis().flatMap(u -> ordonnances.envoyer(u, pharmacieId, f)));
        }).map(Payloads::ordonnance);
    }

    /** Patient : ses ordonnances. Pharmacien : celles reçues par sa pharmacie. */
    @GetMapping
    public Mono<List<Map<String, Object>>> lister() {
        return courant.requis().flatMap(u -> ordonnances.lister(u).map(Payloads::ordonnance).collectList());
    }

    @GetMapping("/{id}")
    public Mono<Map<String, Object>> une(@PathVariable Long id) {
        return courant.requis().flatMap(u -> ordonnances.obtenir(id, u)).map(Payloads::ordonnance);
    }

    /** Téléchargement du fichier : uniquement le patient et la pharmacie destinataire. */
    @GetMapping("/{id}/fichier")
    public Mono<ResponseEntity<byte[]>> fichier(@PathVariable Long id) {
        return courant.requis().flatMap(u -> ordonnances.fichier(id, u))
                .map(f -> ResponseEntity.ok()
                        .contentType(MediaType.parseMediaType(f.contentType()))
                        .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"ordonnance-" + id + "\"")
                        .cacheControl(CacheControl.noStore())
                        .body(f.contenu()));
    }

    public record VerificationRequest(
            @NotBlank(message = "Le résultat est requis (CONFORME, NON_CONFORME ou NON_VERIFIABLE)") String resultat,
            @Size(max = 500, message = "Le motif ne doit pas dépasser 500 caractères") String motif) {
    }

    /** PAP-02 : vérification par la pharmacie destinataire ; la réponse signale un doublon suspect. */
    @PostMapping("/{id}/verification")
    public Mono<Map<String, Object>> verifier(@PathVariable Long id, @Valid @RequestBody VerificationRequest r) {
        ResultatVerification resultat;
        try {
            resultat = ResultatVerification.valueOf(r.resultat().trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return Mono.error(new IllegalArgumentException("Résultat invalide : " + r.resultat()));
        }
        return courant.requis()
                .flatMap(u -> ordonnances.verifier(id, u, resultat, r.motif()))
                .map(Payloads::ordonnance);
    }

    public record TranscriptionRequest(
            @NotEmpty(message = "La transcription doit contenir au moins une ligne") List<@Valid LigneRequest> lignes) {
    }

    /**
     * PAP-03 : l'officine destinataire saisit les lignes d'une ordonnance vérifiée conforme. La
     * réponse est la prescription numérisée (origine NUMERISEE), émise et déjà transmise à l'officine.
     */
    @PostMapping("/{id}/transcription")
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<Map<String, Object>> transcrire(@PathVariable Long id, @Valid @RequestBody TranscriptionRequest r) {
        List<PrescriptionsUseCase.LigneDemandee> lignes = r.lignes().stream().map(LigneRequest::versDemande).toList();
        return courant.requis()
                .flatMap(u -> prescriptions.transcrire(id, u, lignes))
                .map(Payloads::prescription);
    }

    /** {"statut": "VALIDEE|REFUSEE|PRETE|ANNULEE", "motif": "commentaire de la pharmacie"}. */
    @PatchMapping("/{id}/statut")
    public Mono<Map<String, Object>> changerStatut(@PathVariable Long id, @Valid @RequestBody StatutRequest requete) {
        StatutOrdonnance statut = requete.en(StatutOrdonnance.class);
        return courant.requis()
                .flatMap(u -> ordonnances.changerStatut(id, u, statut, requete.motif()))
                .map(Payloads::ordonnance);
    }
}
