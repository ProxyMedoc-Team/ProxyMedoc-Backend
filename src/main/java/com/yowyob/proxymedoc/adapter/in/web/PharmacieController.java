package com.yowyob.proxymedoc.adapter.in.web;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.http.HttpStatus;
import com.yowyob.proxymedoc.application.port.in.ProfilsUseCase;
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
import com.yowyob.proxymedoc.application.port.in.HorairesUseCase;
import com.yowyob.proxymedoc.application.port.in.OffresUseCase;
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
    private final OffresUseCase offres;
    private final HorairesUseCase horaires;
    private final ProfilsUseCase profils;

    public PharmacieController(PharmaciesUseCase pharmacies, RechercheOffresUseCase recherche, UtilisateurCourant courant,
                               OffresUseCase offres, HorairesUseCase horaires, ProfilsUseCase profils) {
        this.profils = profils;
        this.offres = offres;
        this.horaires = horaires;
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
            return pharmacies.lister(viewer.orElse(null)).map(p -> Payloads.pharmacieDto(p, admin)).collectList()
                    .flatMap(l -> avecEtats(l, "id"));
        });
    }

    /**
     * PHA-01 : un patient connecté demande l'ouverture d'une officine. Multipart : pharmacyName,
     * latitude, longitude (au Cameroun), pharmacyPhone, licence, rue, quartier, ville, pointRepere,
     * adresse, horaires, contact ; fichiers agrementMinsante et fichierRc (obligatoires),
     * pharmacyImages (3 au plus). L'officine est EN_ATTENTE ; le demandeur en devient titulaire à la
     * validation par l'administrateur.
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<Map<String, Object>> demanderOuverture(ServerWebExchange exchange) {
        return exchange.getMultipartData().flatMap(parts -> Mono.zip(
                        Multipart.fichier(parts, "agrementMinsante"),
                        Multipart.fichier(parts, "fichierRc"),
                        Multipart.fichiers(parts, "pharmacyImages"))
                .flatMap(f -> {
                    Map<String, String> champs = AuthController.champs(parts);
                    champs.putIfAbsent("pharmacyName", champs.get("nomPharmacie"));
                    champs.put("role", "pharmacie");
                    var demande = AuthController.demande(champs, f.getT1(), f.getT2(), f.getT3());
                    return courant.session().flatMap(session -> courant.requis()
                            .flatMap(u -> profils.demanderOfficine(u, demande, session.jeton())));
                }))
                .map(PharmacieController::demandeOfficine);
    }

    /** PHA-01 : demandes d'ouverture du compte connecté, avec leur statut et le motif d'un rejet. */
    @GetMapping("/mes-demandes")
    public Mono<List<Map<String, Object>>> mesDemandes() {
        return courant.requis().flatMap(profils::mesDemandesOfficine)
                .map(l -> l.stream().map(PharmacieController::demandeOfficine).toList());
    }

    private static Map<String, Object> demandeOfficine(com.yowyob.proxymedoc.domain.model.Pharmacie p) {
        Map<String, Object> m = Payloads.pharmacieDto(p, false);
        m.put("ville", p.getVille());
        m.put("quartier", p.getQuartier());
        m.put("motifStatut", p.getMotifStatut());
        m.put("statutMajLe", p.getStatutMajLe());
        m.put("dateCreation", p.getDateCreation());
        m.put("documentsFournis", p.getAgrementMinsante() != null && p.getFichierRc() != null);
        return m;
    }

    @GetMapping("/validated")
    public Mono<List<Map<String, Object>>> validees() {
        return pharmacies.lister(null).map(p -> Payloads.pharmacieDto(p, false)).collectList().flatMap(l -> avecEtats(l, "id"));
    }

    @GetMapping("/with-stocks")
    public Flux<Map<String, Object>> avecStocks() {
        return pharmacies.validesDetaillees().map(Payloads::pharmacie).collectList()
                .flatMap(l -> avecEtats(l, "id"))
                .flatMapMany(Flux::fromIterable);
    }

    @GetMapping("/{id}")
    public Mono<Map<String, Object>> une(@PathVariable Long id) {
        return courant.optionnel().flatMap(viewer -> pharmacies.trouverVisible(id, viewer.orElse(null))
                .map(p -> Payloads.pharmacieDto(p, viewer.map(u -> u.estAdmin()).orElse(false))))
                .flatMap(m -> avecEtat(id, m));
    }

    /** Une pharmacie avec son catalogue (page produit du patient). */
    @GetMapping("/{id}/details")
    public Mono<Map<String, Object>> details(@PathVariable Long id) {
        return courant.optionnel()
                .flatMap(viewer -> pharmacies.trouverVisible(id, viewer.orElse(null)))
                .flatMap(pharmacies::detailler)
                .map(Payloads::pharmacie)
                .flatMap(m -> avecEtat(id, m));
    }

    /** PHA-04 : semaine, exceptions à venir, gardes validées à venir et état actuel. */
    @GetMapping("/{id}/horaires")
    public Mono<Map<String, Object>> horaires(@PathVariable Long id) {
        return horaires.horairesPublics(id).map(Payloads::horaires);
    }

    /** PHA-03 : officines de garde (garde validée) ce jour-là ; date au format AAAA-MM-JJ, aujourd'hui par défaut. */
    @GetMapping("/de-garde")
    public Mono<List<Map<String, Object>>> deGarde(@RequestParam(required = false) LocalDate date) {
        return horaires.deGarde(date).map(l -> l.stream().map(Payloads::garde).toList());
    }

    /** STK-04 : offres visibles d'une officine validée, avec un indicateur au lieu de la quantité. */
    @GetMapping("/{id}/offres")
    public Mono<List<Map<String, Object>>> offres(@PathVariable Long id) {
        return offres.offresPubliques(id).map(l -> l.stream().map(Payloads::offrePublique).toList());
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

    /**
     * Admin, ancienne route : {"statut": "VALIDEE|SUSPENDUE|REJETEE", "motif": "..."}. Mêmes règles que
     * /api/admin/pharmacies/{id}/valider|rejeter|suspendre|rouvrir, mais le motif reste facultatif.
     */
    @PatchMapping("/{id}/status")
    public Mono<Map<String, Object>> changerStatut(@PathVariable Long id, @Valid @RequestBody StatutRequest requete) {
        return courant.requis()
                .flatMap(admin -> pharmacies.changerStatut(admin, id, requete.statut(), requete.motif()))
                .flatMap(pharmacies::detaillerComplet)
                .flatMap(d -> avecEtat(d.pharmacie().getId(), Payloads.pharmacie(d)))
                .map(m -> Payloads.succes("Statut mis à jour", "pharmacy", m));
    }

    @GetMapping("/me")
    public Mono<Map<String, Object>> maPharmacie() {
        return courant.requis().flatMap(pharmacies::maPharmacie).flatMap(pharmacies::detaillerComplet)
                .flatMap(d -> avecEtat(d.pharmacie().getId(), Payloads.pharmacie(d)));
    }

    @PutMapping("/me")
    public Mono<Map<String, Object>> majInfos(@Valid @RequestBody InfosRequest infos) {
        return courant.requis()
                .flatMap(u -> pharmacies.majInfos(u, infos.versDomaine()))
                .flatMap(pharmacies::detaillerComplet)
                .flatMap(d -> avecEtat(d.pharmacie().getId(), Payloads.pharmacie(d)))
                .map(m -> Payloads.succes("Informations pharmacie mises à jour", "pharmacy", m));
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
                .flatMap(pharmacies::detaillerComplet)
                .flatMap(d -> avecEtat(d.pharmacie().getId(), Payloads.pharmacie(d)))
                .map(m -> Payloads.succes("Photos mises à jour", "pharmacy", m));
    }

    /** Recherche patient multicritère : GET /api/pharmacies/search?q=paracetamol 500&lat=..&lon=.. */
    @GetMapping("/search")
    public Mono<List<Map<String, Object>>> rechercher(@RequestParam(required = false) String q,
                                                      @RequestParam(required = false) Double lat,
                                                      @RequestParam(required = false) Double lon) {
        return courant.optionnel()
                .flatMap(viewer -> recherche.rechercher(q, lat, lon, viewer.orElse(null)))
                .map(Payloads::offres)
                .flatMap(l -> avecEtats(l, "pharmacieId"));
    }

    private Mono<Map<String, Object>> avecEtat(Long pharmacieId, Map<String, Object> m) {
        return horaires.etats(List.of(pharmacieId)).map(etats -> Payloads.avecEtat(m, etats.get(pharmacieId)));
    }

    /** PHA-04 : état de chaque officine (clé de son id dans chaque élément), calculé en une fois. */
    private Mono<List<Map<String, Object>>> avecEtats(List<Map<String, Object>> liste, String cleId) {
        Collection<Long> ids = liste.stream().map(m -> (Long) m.get(cleId)).toList();
        return horaires.etats(ids).map(etats -> liste.stream()
                .map(m -> Payloads.avecEtat(m, etats.get((Long) m.get(cleId))))
                .toList());
    }
}
