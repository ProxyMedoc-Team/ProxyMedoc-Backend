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
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Recherche;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.Stock;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.service.ClassementOffres;
import com.yowyob.proxymedoc.domain.service.ClassementOffres.Offre;
import com.yowyob.proxymedoc.domain.service.ClassementOffres.OffreClassee;
import com.yowyob.proxymedoc.domain.service.ClassementOffres.Tri;
import com.yowyob.proxymedoc.domain.service.Geo;
import com.yowyob.proxymedoc.domain.service.Texte;
import reactor.core.publisher.Mono;

@Service
public class RechercheOffresService implements RechercheOffresUseCase {

    /** Rayon maximal accepté (km) : au-delà, autant ne pas filtrer. */
    public static final double RAYON_MAX_KM = 100;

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
        return classees(requete, avecPosition ? lat : null, avecPosition ? lon : null, null)
                .flatMap(resultats -> enregistrer(requete, viewer, resultats.size()).thenReturn(resultats));
    }

    @Override
    public Mono<Page<OffreClassee>> rechercher(Criteres c, Pagination pagination, Utilisateur viewer) {
        String q = c.q() == null ? "" : c.q().trim();
        if (Texte.normaliser(q).length() < 2) {
            return Mono.error(new IllegalArgumentException("Le texte recherché (q) doit contenir au moins 2 caractères"));
        }
        if ((c.lat() == null) != (c.lon() == null)) {
            return Mono.error(new IllegalArgumentException("lat et lon vont ensemble"));
        }
        boolean avecPosition = c.lat() != null && Geo.estAuCameroun(c.lat(), c.lon());
        Tri tri;
        try {
            tri = Tri.de(c.tri(), avecPosition);
        } catch (IllegalArgumentException e) {
            return Mono.error(e);
        }
        if (c.rayon() != null) {
            if (!avecPosition) {
                return Mono.error(new IllegalArgumentException("Le rayon demande une position (lat, lon) au Cameroun"));
            }
            if (c.rayon() <= 0 || c.rayon() > RAYON_MAX_KM) {
                return Mono.error(new IllegalArgumentException("Le rayon doit être compris entre 0 et " + (int) RAYON_MAX_KM + " km"));
            }
        }
        String quartier = lieu(c.quartier());
        return classees(q, avecPosition ? c.lat() : null, avecPosition ? c.lon() : null, quartier.isEmpty() ? null : quartier)
                .map(liste -> ClassementOffres.trier(liste.stream()
                        .filter(e -> c.rayon() == null || e.distance() <= c.rayon())
                        .toList(), tri))
                .flatMap(liste -> {
                    int debut = (int) Math.min(pagination.decalage(), liste.size());
                    int fin = Math.min(debut + pagination.taille(), liste.size());
                    Page<OffreClassee> page = new Page<>(liste.subList(debut, fin), pagination.page(), pagination.taille(),
                            liste.size());
                    // Une recherche compte une fois (statistiques), pas une fois par page consultée.
                    return pagination.page() == 0 ? enregistrer(q, viewer, liste.size()).thenReturn(page) : Mono.just(page);
                });
    }

    /** Offres réservables des officines validées dont la dénomination correspond, classées. */
    private Mono<List<OffreClassee>> classees(String requete, Double lat, Double lon, String quartier) {
        boolean avecPosition = lat != null;
        return pharmacies.findByStatut(StatutPharmacie.VALIDEE)
                .filter(p -> quartier == null || lieu(p.getQuartier()).contains(quartier)
                        || lieu(p.getAdresse()).contains(quartier))
                .collectMap(Pharmacie::getId)
                .flatMap(validees -> stocks.findReservables()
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
                    return routes.map(r -> ClassementOffres.classer(offres, requete, lat, lon, r));
                });
    }

    /** « Mvog-Ada » et « mvog ada » se valent : sans accents, ponctuation ni espaces multiples. */
    static String lieu(String valeur) {
        return Texte.normaliser(valeur).replaceAll("[^a-z0-9]+", " ").trim();
    }

    private Mono<Void> enregistrer(String requete, Utilisateur viewer, int resultats) {
        return recherches.save(Recherche.de(requete, viewer != null ? viewer.getId() : null, resultats)).then();
    }
}
