package com.yowyob.proxymedoc.application.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.yowyob.proxymedoc.application.port.in.PharmaciesUseCase;
import com.yowyob.proxymedoc.application.port.out.CartographiePort;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockageFichiersPort;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.model.FichierEnvoye;
import com.yowyob.proxymedoc.domain.model.InfosPharmacie;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.Stock;
import com.yowyob.proxymedoc.domain.model.TypeFichier;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.service.Geo;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Service
public class PharmacieService implements PharmaciesUseCase {

    private final PharmacieRepositoryPort pharmacies;
    private final StockRepositoryPort stocks;
    private final MedicamentRepositoryPort medicaments;
    private final StockageFichiersPort fichiers;
    private final CartographiePort cartographie;
    private final Notificateur notificateur;

    public PharmacieService(PharmacieRepositoryPort pharmacies, StockRepositoryPort stocks,
                            MedicamentRepositoryPort medicaments, StockageFichiersPort fichiers,
                            CartographiePort cartographie, Notificateur notificateur) {
        this.pharmacies = pharmacies;
        this.stocks = stocks;
        this.medicaments = medicaments;
        this.fichiers = fichiers;
        this.cartographie = cartographie;
        this.notificateur = notificateur;
    }

    @Override
    public Flux<Pharmacie> lister(Utilisateur viewer) {
        return viewer != null && viewer.estAdmin() ? pharmacies.findAll() : pharmacies.findByStatut(StatutPharmacie.VALIDEE);
    }

    @Override
    public Flux<PharmacieDetaillee> validesDetaillees() {
        return pharmacies.findByStatut(StatutPharmacie.VALIDEE).concatMap(this::detailler);
    }

    @Override
    public Mono<Pharmacie> trouverVisible(Long id, Utilisateur viewer) {
        return pharmacies.findById(id)
                .filter(p -> p.estVisiblePar(viewer))
                .switchIfEmpty(Mono.error(new IntrouvableException("Pharmacie introuvable")));
    }

    @Override
    public Mono<PharmacieDetaillee> detailler(Pharmacie pharmacie) {
        return detailler(pharmacie, false);
    }

    @Override
    public Mono<PharmacieDetaillee> detaillerComplet(Pharmacie pharmacie) {
        return detailler(pharmacie, true);
    }

    private Mono<PharmacieDetaillee> detailler(Pharmacie pharmacie, boolean complet) {
        return stocks.findByPharmacieId(pharmacie.getId())
                .filter(s -> complet || s.estVisibleDuPublic())
                .collectList()
                .flatMap(liste -> medicaments.findAllById(liste.stream().map(Stock::getMedicamentId).toList())
                        .collectMap(Medicament::getId)
                        .map(parId -> new PharmacieDetaillee(pharmacie, liste.stream()
                                .filter(s -> parId.containsKey(s.getMedicamentId()))
                                .map(s -> new LigneCatalogue(parId.get(s.getMedicamentId()), s))
                                .sorted(Comparator.comparing(l -> Objects.toString(l.medicament().getDenomination(), "")))
                                .toList(), complet)));
    }

    @Override
    public Mono<Pharmacie> maPharmacie(Utilisateur pharmacien) {
        if (pharmacien == null || pharmacien.getRole() != Role.PHARMACIE || pharmacien.getPharmacieId() == null) {
            return Mono.error(new IntrouvableException("Aucune pharmacie associée à ce compte"));
        }
        return pharmacies.findById(pharmacien.getPharmacieId())
                .switchIfEmpty(Mono.error(new IntrouvableException("Aucune pharmacie associée à ce compte")));
    }

    @Override
    @Transactional
    public Mono<Pharmacie> changerStatut(Long id, String statut, String motif) {
        StatutPharmacie nouveau;
        try {
            nouveau = StatutPharmacie.valueOf(statut == null ? "" : statut.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return Mono.error(new IllegalArgumentException("Statut invalide"));
        }
        return pharmacies.findById(id)
                .switchIfEmpty(Mono.error(new IntrouvableException("Pharmacie introuvable")))
                .flatMap(p -> {
                    p.setStatut(nouveau);
                    return pharmacies.save(p);
                })
                .flatMap(saved -> notificateur.notifierPharmacie(saved.getId(), TypeNotification.COMPTE,
                        messageStatut(saved, motif)).thenReturn(saved));
    }

    private static String messageStatut(Pharmacie p, String motif) {
        String suffixe = motif == null || motif.isBlank() ? "" : " Motif : " + motif.trim();
        return switch (p.getStatut()) {
            case VALIDEE -> "Votre pharmacie « " + p.getNom() + " » a été validée : elle est désormais visible des patients.";
            case SUSPENDUE -> "Votre pharmacie « " + p.getNom() + " » a été suspendue." + suffixe;
            case REJETEE -> "Votre demande d'inscription pour « " + p.getNom() + " » a été rejetée." + suffixe;
            case EN_ATTENTE -> "Votre pharmacie « " + p.getNom() + " » est de nouveau en attente de validation.";
        };
    }

    @Override
    @Transactional
    public Mono<Pharmacie> majInfos(Utilisateur pharmacien, InfosPharmacie infos) {
        return maPharmacie(pharmacien).flatMap(p -> {
            String ancienNom = p.getNom();
            String ancienneLicence = p.getNumeroLicence();
            p.appliquer(infos);
            return pharmacies.save(p).flatMap(saved -> {
                // Le nom et la licence ont été vérifiés par l'admin à la validation : on le prévient d'un changement.
                boolean nomChange = !Objects.equals(ancienNom, saved.getNom());
                boolean licenceChange = !Objects.equals(ancienneLicence, saved.getNumeroLicence());
                if (!saved.estValidee() || !(nomChange || licenceChange)) {
                    return Mono.just(saved);
                }
                String quoi = nomChange && licenceChange ? "son nom et son numéro de licence"
                        : nomChange ? "son nom (désormais « " + saved.getNom() + " »)" : "son numéro de licence";
                return notificateur.notifierAdmins(TypeNotification.COMPTE,
                        "La pharmacie « " + ancienNom + " » a modifié " + quoi + ". Vérifiez si nécessaire.")
                        .thenReturn(saved);
            });
        });
    }

    @Override
    // Une seule sauvegarde en base : on ne garde pas de transaction ouverte pendant l'écriture
    // des photos sur disque.
    public Mono<Pharmacie> majPhotos(Utilisateur pharmacien, List<FichierEnvoye> envoyes, List<Integer> supprimer) {
        return maPharmacie(pharmacien).flatMap(p -> {
            String[] urls = {p.getPhoto1Url(), p.getPhoto2Url(), p.getPhoto3Url()};
            if (supprimer != null) {
                for (Integer n : supprimer) {
                    if (n != null && n >= 1 && n <= 3) urls[n - 1] = null;
                }
            }
            List<FichierEnvoye> liste = envoyes == null ? List.of() : new ArrayList<>(envoyes);
            return Flux.range(0, Math.min(3, liste.size()))
                    .filter(i -> liste.get(i) != null && !liste.get(i).estVide())
                    .concatMap(i -> fichiers.stocker(liste.get(i), "pharmacies", "images", TypeFichier.IMAGE)
                            .doOnNext(url -> urls[i] = url))
                    .then(Mono.fromSupplier(() -> {
                        p.setPhoto1Url(urls[0]);
                        p.setPhoto2Url(urls[1]);
                        p.setPhoto3Url(urls[2]);
                        return p;
                    }))
                    .flatMap(pharmacies::save);
        });
    }

    @Override
    public Mono<ResultatItineraire> itineraire(Long id, Utilisateur viewer, double lat, double lon) {
        return trouverVisible(id, viewer).flatMap(p -> {
            if (p.getLatitude() == null || p.getLongitude() == null) {
                return Mono.error(new IntrouvableException("Position de la pharmacie inconnue"));
            }
            if (!Geo.estAuCameroun(lat, lon)) {
                return Mono.error(new IllegalArgumentException(
                        "Votre position est hors du Cameroun : choisissez votre quartier pour calculer l'itinéraire"));
            }
            return cartographie.itineraire(lat, lon, p.getLatitude(), p.getLongitude())
                    .map(r -> new ResultatItineraire(r.points(), Math.round(r.distanceKm() * 10.0) / 10.0,
                            Math.round(r.dureeMin()), "ors"))
                    // Repli : ligne droite si le calcul d'itinéraire est indisponible (clé, quota, réseau...).
                    .defaultIfEmpty(new ResultatItineraire(
                            Arrays.asList(List.of(lat, lon), List.of(p.getLatitude(), p.getLongitude())),
                            null, null, "fallback"));
        });
    }
}
