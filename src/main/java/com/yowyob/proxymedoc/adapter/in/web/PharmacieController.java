package com.yowyob.proxymedoc.adapter.in.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.PharmaciesUseCase;
import com.yowyob.proxymedoc.application.port.in.RechercheOffresUseCase;
import com.yowyob.proxymedoc.domain.model.FichierEnvoye;
import com.yowyob.proxymedoc.domain.model.InfosPharmacie;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Pharmacies. Seules les pharmacies validées sont publiques ; l'admin voit tout, un pharmacien voit la sienne. */
@RestController
@RequestMapping("/api/pharmacies")
public class PharmacieController {

    private final PharmaciesUseCase pharmacies;
    private final RechercheOffresUseCase recherche;
    private final UtilisateurCourant courant;

    public PharmacieController(PharmaciesUseCase pharmacies, RechercheOffresUseCase recherche, UtilisateurCourant courant) {
        this.pharmacies = pharmacies;
        this.recherche = recherche;
        this.courant = courant;
    }

    /** Champs modifiables par le pharmacien (null = inchangé, texte vide = effacé). */
    public record InfosRequest(
            @Size(max = 200, message = "Nom trop long") String nom,
            @Size(max = 255, message = "Rue trop longue") String rue,
            @Size(max = 150, message = "Quartier trop long") String quartier,
            @Size(max = 150, message = "Ville trop longue") String ville,
            @Size(max = 255, message = "Point de repère trop long") String pointRepere,
            @Size(max = 1000, message = "Adresse trop longue") String adresse,
            @Size(max = 50, message = "Téléphone trop long") String telephone,
            @Size(max = 255, message = "Contact trop long") String contact,
            @Size(max = 100, message = "Numéro de licence trop long") String numeroLicence,
            @Size(max = 1000, message = "Horaires trop longs") String horaires,
            Double latitude, Double longitude, Boolean estDeGarde) {

        InfosPharmacie versDomaine() {
            return new InfosPharmacie(nom, rue, quartier, ville, pointRepere, adresse, telephone, contact,
                    numeroLicence, horaires, latitude, longitude, estDeGarde);
        }
    }

    @GetMapping
    public Mono<List<Map<String, Object>>> lister() {
        return courant.optionnel().flatMap(viewer -> {
            boolean admin = viewer.map(u -> u.estAdmin()).orElse(false);
            return pharmacies.lister(viewer.orElse(null)).map(p -> Payloads.pharmacieDto(p, admin)).collectList();
        });
    }

    @GetMapping("/validated")
    public Mono<List<Map<String, Object>>> validees() {
        return pharmacies.lister(null).map(p -> Payloads.pharmacieDto(p, false)).collectList();
    }

    @GetMapping("/with-stocks")
    public Flux<Map<String, Object>> avecStocks() {
        return pharmacies.validesDetaillees().map(Payloads::pharmacie);
    }

    @GetMapping("/{id}")
    public Mono<Map<String, Object>> une(@PathVariable Long id) {
        return courant.optionnel().flatMap(viewer -> pharmacies.trouverVisible(id, viewer.orElse(null))
                .map(p -> Payloads.pharmacieDto(p, viewer.map(u -> u.estAdmin()).orElse(false))));
    }

    /** Une pharmacie avec son catalogue (page produit du patient). */
    @GetMapping("/{id}/details")
    public Mono<Map<String, Object>> details(@PathVariable Long id) {
        return courant.optionnel()
                .flatMap(viewer -> pharmacies.trouverVisible(id, viewer.orElse(null)))
                .flatMap(pharmacies::detailler)
                .map(Payloads::pharmacie);
    }

    @GetMapping("/{id}/itineraire")
    public Mono<Map<String, Object>> itineraire(@PathVariable Long id, @RequestParam double lat, @RequestParam double lon) {
        return courant.optionnel()
                .flatMap(viewer -> pharmacies.itineraire(id, viewer.orElse(null), lat, lon))
                .map(r -> {
                    Map<String, Object> m = new java.util.HashMap<>();
                    m.put("geometry", r.geometrie());
                    m.put("distanceKm", r.distanceKm());
                    m.put("durationMin", r.dureeMin());
                    m.put("source", r.source());
                    return m;
                });
    }

    /** Admin : {"statut": "VALIDEE|SUSPENDUE|REJETEE|EN_ATTENTE", "motif": "..."}. */
    @PatchMapping("/{id}/status")
    public Mono<Map<String, Object>> changerStatut(@PathVariable Long id, @Valid @RequestBody StatutRequest requete) {
        return pharmacies.changerStatut(id, requete.statut(), requete.motif())
                .flatMap(pharmacies::detailler)
                .map(d -> Payloads.succes("Statut mis à jour", "pharmacy", Payloads.pharmacie(d)));
    }

    @GetMapping("/me")
    public Mono<Map<String, Object>> maPharmacie() {
        return courant.requis().flatMap(pharmacies::maPharmacie).flatMap(pharmacies::detailler).map(d -> Payloads.pharmacie(d, true));
    }

    @PutMapping("/me")
    public Mono<Map<String, Object>> majInfos(@Valid @RequestBody InfosRequest infos) {
        return courant.requis()
                .flatMap(u -> pharmacies.majInfos(u, infos.versDomaine()))
                .flatMap(pharmacies::detailler)
                .map(d -> Payloads.succes("Informations pharmacie mises à jour", "pharmacy", Payloads.pharmacie(d, true)));
    }

    /** Multipart : photo1, photo2, photo3 remplacent leur emplacement ; supprimer=1,3 vide les emplacements. */
    @PutMapping(value = "/me/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Mono<Map<String, Object>> majPhotos(ServerWebExchange exchange) {
        return exchange.getMultipartData().flatMap(parts -> {
            List<Integer> supprimer = new ArrayList<>();
            for (String v : Multipart.valeurs(parts, "supprimer")) {
                try {
                    supprimer.add(Integer.parseInt(v));
                } catch (NumberFormatException e) {
                    return Mono.error(new IllegalArgumentException("Emplacement de photo invalide : " + v));
                }
            }
            return Mono.zip(Multipart.fichier(parts, "photo1"), Multipart.fichier(parts, "photo2"), Multipart.fichier(parts, "photo3"))
                    .flatMap(t -> courant.requis().flatMap(u -> pharmacies.majPhotos(u,
                            List.<FichierEnvoye>of(t.getT1(), t.getT2(), t.getT3()), supprimer)));
        })
                .flatMap(pharmacies::detailler)
                .map(d -> Payloads.succes("Photos mises à jour", "pharmacy", Payloads.pharmacie(d, true)));
    }

    /** Recherche patient multicritère : GET /api/pharmacies/search?q=paracetamol 500&lat=..&lon=.. */
    @GetMapping("/search")
    public Mono<List<Map<String, Object>>> rechercher(@RequestParam(required = false) String q,
                                                      @RequestParam(required = false) Double lat,
                                                      @RequestParam(required = false) Double lon) {
        return courant.optionnel()
                .flatMap(viewer -> recherche.rechercher(q, lat, lon, viewer.orElse(null)))
                .map(Payloads::offres);
    }
}
