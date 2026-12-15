package com.yowyob.proxymedoc.adapter.in.web;

import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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
import org.springframework.web.server.ServerWebExchange;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.CatalogueUseCase;
import com.yowyob.proxymedoc.application.port.in.CatalogueUseCase.Suggestion;
import com.yowyob.proxymedoc.domain.model.Medicament;
import reactor.core.publisher.Mono;

/**
 * Médicaments. Chaque pharmacie a son propre catalogue : la même dénomination peut exister dans
 * plusieurs pharmacies, avec des prix différents.
 */
@RestController
@RequestMapping("/api/medicaments")
public class MedicamentController {

    private final CatalogueUseCase catalogue;
    private final UtilisateurCourant courant;

    public MedicamentController(CatalogueUseCase catalogue, UtilisateurCourant courant) {
        this.catalogue = catalogue;
        this.courant = courant;
    }

    public record MedicamentRequest(
            @NotBlank(message = "La dénomination du médicament est requise") String denomination,
            String categorie,
            String description,
            @NotNull(message = "Le prix est requis") @Min(value = 0, message = "Le prix doit être >= 0") Double prixUnitaire,
            String formeGalenique,
            String dosage,
            Boolean exigeOrdonnance,
            String imageUrl,
            String noticeUrl) {

        Medicament versDomaine() {
            Medicament m = new Medicament();
            m.setDenomination(denomination);
            m.setCategorie(categorie);
            m.setDescription(description);
            m.setFormeGalenique(formeGalenique);
            m.setDosage(dosage);
            m.setExigeOrdonnance(exigeOrdonnance);
            m.setImageUrl(imageUrl);
            m.setNoticeUrl(noticeUrl);
            return m;
        }
    }

    /** seuilAlerte : en dessous de cette quantité, la pharmacie est prévenue (« stock bas »). */
    public record StockRequest(Integer quantiteDisponible, Double prixUnitaire, Integer seuilAlerte) {
    }

    /** Tous les médicaments, ou le catalogue d'une pharmacie avec ?pharmacieId=. */
    @GetMapping
    public Mono<List<Map<String, Object>>> lister(@RequestParam(required = false) Long pharmacieId) {
        return catalogue.catalogue(pharmacieId).map(Payloads::medicamentDto).collectList();
    }

    @GetMapping("/{id}")
    public Mono<Map<String, Object>> un(@PathVariable Long id) {
        return catalogue.fiche(id).map(Payloads::medicamentDto);
    }

    /** Ajoute un médicament au catalogue de la pharmacie du pharmacien connecté. */
    @PostMapping
    public Mono<Map<String, Object>> creer(@Valid @RequestBody MedicamentRequest requete) {
        return courant.requis()
                .flatMap(u -> catalogue.creer(u, requete.versDomaine(), null, requete.prixUnitaire(), null, null))
                .map(Payloads::medicamentDto);
    }

    /** Modifie la fiche : pharmacien propriétaire, ou admin (modération). */
    @PutMapping("/{id}")
    public Mono<Map<String, Object>> modifier(@PathVariable Long id, @Valid @RequestBody MedicamentRequest requete) {
        return courant.requis().flatMap(u -> catalogue.modifier(u, id, requete.versDomaine())).map(Payloads::medicamentDto);
    }

    @PostMapping(value = "/with-files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Mono<Map<String, Object>> creerAvecFichiers(ServerWebExchange exchange) {
        return exchange.getMultipartData().flatMap(parts -> {
            Medicament m = new Medicament();
            m.setDenomination(Multipart.texte(parts, "denomination"));
            m.setCategorie(Multipart.texte(parts, "categorie"));
            m.setDescription(Multipart.texte(parts, "description"));
            m.setFormeGalenique(Multipart.texte(parts, "formeGalenique"));
            m.setDosage(Multipart.texte(parts, "dosage"));
            m.setExigeOrdonnance(Boolean.parseBoolean(Multipart.texte(parts, "exigeOrdonnance")));
            Double prix = nombre(Multipart.texte(parts, "prixUnitaire"), "Prix");
            Double stock = nombre(Multipart.texte(parts, "stock"), "Stock");
            return Mono.zip(Multipart.fichier(parts, "photo"), Multipart.fichier(parts, "notice"))
                    .flatMap(f -> courant.requis().flatMap(u -> catalogue.creer(u, m,
                            stock == null ? null : stock.intValue(), prix, f.getT1(), f.getT2())));
        }).map(Payloads::medicamentDto);
    }

    /** Stock, prix et seuil d'alerte d'un médicament du catalogue de la pharmacie connectée. */
    @PutMapping("/{id}/stock")
    public Mono<Map<String, Object>> majStock(@PathVariable Long id, @RequestBody(required = false) StockRequest requete) {
        StockRequest r = requete != null ? requete : new StockRequest(null, null, null);
        return courant.requis()
                .flatMap(u -> catalogue.majStock(u, id, r.quantiteDisponible(), r.prixUnitaire(), r.seuilAlerte()))
                .map(s -> Map.<String, Object>of("success", true, "stock", s.quantite()));
    }

    /** Retire le médicament du catalogue de la pharmacie connectée. */
    @DeleteMapping("/{id}/stock")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Mono<Void> retirer(@PathVariable Long id) {
        return courant.requis().flatMap(u -> catalogue.retirer(u, id));
    }

    /** Suggestions pendant la saisie du patient : GET /api/medicaments/search-advanced?q=Paracétamol 500mg */
    @GetMapping("/search-advanced")
    public Mono<List<Suggestion>> suggestions(@RequestParam(name = "q", required = false) String q) {
        if (q == null || q.isBlank()) {
            return Mono.error(new IllegalArgumentException("Le texte recherché est requis"));
        }
        return catalogue.suggestions(q);
    }

    private static Double nombre(String valeur, String champ) {
        if (valeur == null || valeur.isBlank()) {
            return null;
        }
        try {
            return Double.parseDouble(valeur.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(champ + " invalide : " + valeur);
        }
    }
}
