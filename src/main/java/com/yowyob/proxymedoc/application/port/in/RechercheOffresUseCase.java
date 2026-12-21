package com.yowyob.proxymedoc.application.port.in;

import java.util.List;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.service.ClassementOffres.OffreClassee;
import reactor.core.publisher.Mono;

/** « Où trouver ce médicament ? » : offres des pharmacies validées, classées. */
public interface RechercheOffresUseCase {

    /**
     * REC-01 / REC-02. tri : distance, prix ou combine (défaut : combine avec position, prix sinon).
     * rayon en km (demande une position). quartier : filtre sur le quartier de l'officine.
     */
    record Criteres(String q, Double lat, Double lon, String tri, Double rayon, String quartier) {
    }

    /** Ancienne route /api/pharmacies/search. Une position hors du Cameroun est ignorée. */
    Mono<List<OffreClassee>> rechercher(String requete, Double lat, Double lon, Utilisateur viewer);

    /** REC-01 / REC-02 : seules les offres réservables (publiées, actives, délivrables, disponibles). */
    Mono<Page<OffreClassee>> rechercher(Criteres criteres, Pagination pagination, Utilisateur viewer);
}
