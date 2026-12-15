package com.yowyob.proxymedoc.application.port.in;

import java.util.List;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.service.ClassementOffres.OffreClassee;
import reactor.core.publisher.Mono;

/** « Où trouver ce médicament ? » : offres des pharmacies validées, classées. */
public interface RechercheOffresUseCase {

    /** Une position hors du Cameroun est ignorée. La recherche est enregistrée pour les statistiques. */
    Mono<List<OffreClassee>> rechercher(String requete, Double lat, Double lon, Utilisateur viewer);
}
