package com.yowyob.proxymedoc.adapter.in.web;

import static com.yowyob.proxymedoc.adapter.in.web.Listes.TRI_OFFRES;
import static com.yowyob.proxymedoc.adapter.in.web.Listes.TRI_DATE;
import com.yowyob.proxymedoc.domain.model.Tri;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.OffresUseCase;
import com.yowyob.proxymedoc.application.port.in.OffresUseCase.ModificationOffre;
import com.yowyob.proxymedoc.application.port.in.OffresUseCase.NouvelleOffre;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.TypeMouvement;
import reactor.core.publisher.Mono;

/**
 * Bloc 2 — espace officine : offres (STK-01), mouvements de stock (STK-02), alertes (STK-03),
 * désactivation (STK-05). L'identifiant d'une offre est celui du médicament de son catalogue.
 */
@RestController
@RequestMapping("/api/officine")
public class OffreController {

    private final OffresUseCase offres;
    private final UtilisateurCourant courant;

    public OffreController(OffresUseCase offres, UtilisateurCourant courant) {
        this.offres = offres;
        this.courant = courant;
    }

    public record OffreRequest(
            @NotBlank(message = "La dénomination du médicament est requise") String denomination,
            String categorie,
            String description,
            String formeGalenique,
            String dosage,
            Boolean exigeOrdonnance,
            String imageUrl,
            String noticeUrl,
            @NotNull(message = "Le prix est requis (FCFA entiers)") Long prix,
            Integer quantiteInitiale,
            Integer seuilAlerte,
            Boolean publiee,
            Boolean delivrable,
            /** Unité dans laquelle l'offre est vendue (boîte, flacon…) : requise pour couvrir une ordonnance. */
            String uniteVente) {

        NouvelleOffre versDomaine() {
            Medicament m = new Medicament();
            m.setDenomination(denomination);
            m.setCategorie(categorie);
            m.setDescription(description);
            m.setFormeGalenique(formeGalenique);
            m.setDosage(dosage);
            m.setExigeOrdonnance(exigeOrdonnance);
            m.setImageUrl(imageUrl);
            m.setNoticeUrl(noticeUrl);
            return new NouvelleOffre(m, prix, quantiteInitiale, seuilAlerte, publiee, delivrable, uniteVente);
        }
    }

    public record ModificationRequest(Long prix, Boolean publiee, Boolean delivrable, Integer seuilAlerte, String uniteVente) {
    }

    /** type : ENTREE, SORTIE (quantité &gt; 0), AJUSTEMENT (signé, ≠ 0), INVENTAIRE (quantité comptée). */
    public record MouvementRequest(@NotNull(message = "Le type est requis") TypeMouvement type,
                                   @NotNull(message = "La quantité est requise") Integer quantite,
                                   @NotBlank(message = "Le motif est requis") String motif) {
    }

    @GetMapping("/offres")
    public Mono<Map<String, Object>> lister(@RequestParam(required = false) String q,
                                            @RequestParam(required = false) String etat,
                                            @RequestParam(required = false) Boolean sousSeuil,
                                            @RequestParam(required = false) Integer page,
                                            @RequestParam(required = false) Integer taille,
                                            @RequestParam(required = false) String tri) {
        Pagination p = Pagination.de(page, taille, Tri.lire(tri, TRI_OFFRES, null));
        return courant.requis()
                .flatMap(u -> offres.mesOffres(u, q, etat, sousSeuil, p))
                .map(r -> Payloads.page(r, Payloads::offreOfficine));
    }

    @PostMapping("/offres")
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<Map<String, Object>> creer(@Valid @RequestBody OffreRequest requete) {
        return courant.requis().flatMap(u -> offres.creer(u, requete.versDomaine())).map(Payloads::offreOfficine);
    }

    @GetMapping("/offres/{id}")
    public Mono<Map<String, Object>> une(@PathVariable Long id) {
        return courant.requis().flatMap(u -> offres.monOffre(u, id)).map(Payloads::offreOfficine);
    }

    /** Prix, unité de vente, visibilité (publiee), délivrabilité et seuil d'alerte ; le stock passe par /mouvements. */
    @PatchMapping("/offres/{id}")
    public Mono<Map<String, Object>> modifier(@PathVariable Long id, @RequestBody ModificationRequest r) {
        return courant.requis()
                .flatMap(u -> offres.modifier(u, id, new ModificationOffre(r.prix(), r.publiee(), r.delivrable(), r.seuilAlerte(), r.uniteVente())))
                .map(Payloads::offreOfficine);
    }

    @PostMapping("/offres/{id}/desactiver")
    public Mono<Map<String, Object>> desactiver(@PathVariable Long id) {
        return courant.requis().flatMap(u -> offres.desactiver(u, id)).map(Payloads::offreOfficine);
    }

    @PostMapping("/offres/{id}/reactiver")
    public Mono<Map<String, Object>> reactiver(@PathVariable Long id) {
        return courant.requis().flatMap(u -> offres.reactiver(u, id)).map(Payloads::offreOfficine);
    }

    @PostMapping("/offres/{id}/mouvements")
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<Map<String, Object>> mouvement(@PathVariable Long id, @Valid @RequestBody MouvementRequest r) {
        return courant.requis()
                .flatMap(u -> offres.mouvement(u, id, r.type(), r.quantite(), r.motif()))
                .map(Payloads::resultatMouvement);
    }

    @GetMapping("/offres/{id}/mouvements")
    public Mono<Map<String, Object>> mouvements(@PathVariable Long id,
                                                @RequestParam(required = false) Integer page,
                                                @RequestParam(required = false) Integer taille,
                                                @RequestParam(required = false) String tri) {
        Pagination p = Pagination.de(page, taille, Tri.lire(tri, TRI_DATE, null));
        return courant.requis().flatMap(u -> offres.mouvements(u, id, p)).map(r -> Payloads.page(r, Payloads::mouvement));
    }

    /** STK-03 : offres actives en rupture ou au seuil d'alerte, les plus urgentes d'abord. */
    @GetMapping("/alertes")
    public Mono<List<Map<String, Object>>> alertes() {
        return courant.requis().flatMap(offres::alertes).map(l -> l.stream().map(Payloads::offreOfficine).toList());
    }
}
