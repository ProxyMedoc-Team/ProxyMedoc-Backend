package com.yowyob.proxymedoc.adapter.in.web;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.HorairesUseCase;
import com.yowyob.proxymedoc.application.port.in.RechercheOffresUseCase;
import com.yowyob.proxymedoc.application.port.in.RechercheOffresUseCase.Criteres;
import com.yowyob.proxymedoc.domain.model.Pagination;
import reactor.core.publisher.Mono;

/**
 * Bloc 2 — REC-01 / REC-02 : recherche publique paginée. Seules les offres réservables (publiées,
 * actives, délivrables, avec du disponible) d'officines validées apparaissent, sans quantité exacte.
 */
@RestController
@RequestMapping("/api/recherche")
public class RechercheController {

    private final RechercheOffresUseCase recherche;
    private final HorairesUseCase horaires;
    private final UtilisateurCourant courant;

    public RechercheController(RechercheOffresUseCase recherche, HorairesUseCase horaires, UtilisateurCourant courant) {
        this.recherche = recherche;
        this.horaires = horaires;
        this.courant = courant;
    }

    /** GET /api/recherche?q=paracetamol 500&lat=3.87&lon=11.52&tri=distance|prix|combine&rayon=5&quartier=Bastos&page=0&taille=20 */
    @GetMapping
    public Mono<Map<String, Object>> rechercher(@RequestParam(required = false) String q,
                                                @RequestParam(required = false) Double lat,
                                                @RequestParam(required = false) Double lon,
                                                @RequestParam(required = false) String tri,
                                                @RequestParam(required = false) Double rayon,
                                                @RequestParam(required = false) String quartier,
                                                @RequestParam(required = false) Integer page,
                                                @RequestParam(required = false) Integer taille) {
        Pagination p = Pagination.de(page, taille);
        Criteres c = new Criteres(q, lat, lon, tri, rayon, quartier);
        return courant.optionnel()
                .flatMap(viewer -> recherche.rechercher(c, p, viewer.orElse(null)))
                .flatMap(resultats -> horaires.etats(resultats.contenu().stream().map(e -> e.offre().pharmacie().getId()).toList())
                        .map(etats -> Payloads.page(resultats,
                                e -> Payloads.resultatRecherche(e, etats.get(e.offre().pharmacie().getId())))));
    }
}
