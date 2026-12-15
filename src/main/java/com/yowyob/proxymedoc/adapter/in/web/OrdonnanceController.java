package com.yowyob.proxymedoc.adapter.in.web;

import java.util.List;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import jakarta.validation.Valid;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.OrdonnancesUseCase;
import com.yowyob.proxymedoc.domain.model.StatutOrdonnance;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/ordonnances")
public class OrdonnanceController {

    private final OrdonnancesUseCase ordonnances;
    private final UtilisateurCourant courant;

    public OrdonnanceController(OrdonnancesUseCase ordonnances, UtilisateurCourant courant) {
        this.ordonnances = ordonnances;
        this.courant = courant;
    }

    /** Multipart : champ « pharmacieId » + fichier « fichier » (PDF, JPG, PNG ou WEBP, 10 Mo max). */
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

    /** {"statut": "VALIDEE|REFUSEE|PRETE|ANNULEE", "motif": "commentaire de la pharmacie"}. */
    @PatchMapping("/{id}/statut")
    public Mono<Map<String, Object>> changerStatut(@PathVariable Long id, @Valid @RequestBody StatutRequest requete) {
        StatutOrdonnance statut = requete.en(StatutOrdonnance.class);
        return courant.requis()
                .flatMap(u -> ordonnances.changerStatut(id, u, statut, requete.motif()))
                .map(Payloads::ordonnance);
    }
}
