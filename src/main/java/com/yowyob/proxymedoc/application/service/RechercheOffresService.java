package com.yowyob.proxymedoc.application.service;

import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import com.yowyob.proxymedoc.application.port.in.RechercheOffresUseCase;
import com.yowyob.proxymedoc.application.port.out.CartographiePort;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.RechercheRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Recherche;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.Stock;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.service.ClassementOffres;
import com.yowyob.proxymedoc.domain.service.ClassementOffres.Offre;
import com.yowyob.proxymedoc.domain.service.ClassementOffres.OffreClassee;
import com.yowyob.proxymedoc.domain.service.Geo;
import reactor.core.publisher.Mono;

@Service
public class RechercheOffresService implements RechercheOffresUseCase {

    private final PharmacieRepositoryPort pharmacies;
    private final StockRepositoryPort stocks;
    private final MedicamentRepositoryPort medicaments;
    private final RechercheRepositoryPort recherches;
    private final CartographiePort cartographie;

    public RechercheOffresService(PharmacieRepositoryPort pharmacies, StockRepositoryPort stocks,
                                  MedicamentRepositoryPort medicaments, RechercheRepositoryPort recherches,
                                  CartographiePort cartographie) {
        this.pharmacies = pharmacies;
        this.stocks = stocks;
        this.medicaments = medicaments;
        this.recherches = recherches;
        this.cartographie = cartographie;
    }

    @Override
    public Mono<List<OffreClassee>> rechercher(String requete, Double lat, Double lon, Utilisateur viewer) {
        if (requete == null || requete.isBlank()) {
            return Mono.just(List.of());
        }
        // Une position hors du Cameroun (VPN, GPS erroné...) fausserait le classement : on l'ignore.
        boolean avecPosition = lat != null && lon != null && Geo.estAuCameroun(lat, lon);
        return pharmacies.findByStatut(StatutPharmacie.VALIDEE).collectMap(Pharmacie::getId)
                .flatMap(validees -> stocks.findEnStock()
                        .filter(s -> validees.containsKey(s.getPharmacieId()))
                        .collectList()
                        .flatMap(enStock -> medicaments.findAllById(enStock.stream().map(Stock::getMedicamentId).distinct().toList())
                                .collectMap(Medicament::getId)
                                .map(meds -> enStock.stream()
                                        .filter(s -> meds.containsKey(s.getMedicamentId()))
                                        .map(s -> new Offre(s, meds.get(s.getMedicamentId()), validees.get(s.getPharmacieId())))
                                        .toList())))
                .map(offres -> ClassementOffres.filtrer(offres, requete, avecPosition))
                .flatMap(offres -> {
                    if (offres.isEmpty()) {
                        return Mono.just(List.<OffreClassee>of());
                    }
                    // Distances routières uniquement pour les pharmacies qui ont une offre.
                    Mono<Map<Long, Double>> routes = avecPosition
                            ? cartographie.distancesRoutieres(lat, lon, offres.stream().map(Offre::pharmacie).distinct().toList())
                                    .defaultIfEmpty(Map.of())
                            : Mono.just(Map.of());
                    return routes.map(r -> ClassementOffres.classer(offres, requete,
                            avecPosition ? lat : null, avecPosition ? lon : null, r));
                })
                .flatMap(resultats -> recherches
                        .save(Recherche.de(requete, viewer != null ? viewer.getId() : null, resultats.size()))
                        .thenReturn(resultats));
    }
}
