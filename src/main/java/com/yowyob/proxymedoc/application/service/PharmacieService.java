package com.yowyob.proxymedoc.application.service;

import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.DecisionAgrement;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.application.port.in.Page;
import java.time.LocalDateTime;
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
    private final UtilisateurRepositoryPort utilisateurs;

    public PharmacieService(PharmacieRepositoryPort pharmacies, StockRepositoryPort stocks,
                            MedicamentRepositoryPort medicaments, StockageFichiersPort fichiers,
                            CartographiePort cartographie, Notificateur notificateur,
                            UtilisateurRepositoryPort utilisateurs) {
        this.utilisateurs = utilisateurs;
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
        return ControleAcces.exigerAcces(pharmacies.findById(id), viewer, (u, p) -> p.estVisiblePar(u),
                "consulter la pharmacie", "Pharmacie");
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
    public Mono<Page<Pharmacie>> parStatut(StatutPharmacie statut, Pagination pagination) {
        return pharmacies.parStatut(statut, pagination);
    }

    @Override
    @Transactional
    public Mono<Pharmacie> deciderAgrement(Utilisateur admin, Long id, DecisionAgrement decision, String motif) {
        String m;
        try {
            m = decision.verifierMotif(motif, true);
        } catch (IllegalArgumentException e) {
            return Mono.error(e);
        }
        return pharmacies.findById(id)
                .switchIfEmpty(Mono.error(new IntrouvableException("Pharmacie introuvable")))
                .flatMap(p -> appliquer(admin, p, decision, m));
    }

    @Override
    @Transactional
    public Mono<Pharmacie> changerStatut(Utilisateur admin, Long id, String statut, String motif) {
        StatutPharmacie cible;
        try {
            cible = StatutPharmacie.valueOf(statut == null ? "" : statut.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return Mono.error(new IllegalArgumentException("Statut invalide"));
        }
        return pharmacies.findById(id)
                .switchIfEmpty(Mono.error(new IntrouvableException("Pharmacie introuvable")))
                .flatMap(p -> {
                    // Ancienne interface : la décision se déduit du statut demandé ; le motif reste facultatif.
                    DecisionAgrement decision = DecisionAgrement.pourStatut(p.getStatut(), cible);
                    return appliquer(admin, p, decision, decision.verifierMotif(motif, false));
                });
    }

    /** Une seule décision gagne : la mise à jour n'a lieu que si le statut n'a pas changé entre-temps. */
    private Mono<Pharmacie> appliquer(Utilisateur admin, Pharmacie p, DecisionAgrement decision, String motif) {
        decision.verifierDepuis(p.getStatut());
        LocalDateTime maintenant = LocalDateTime.now();
        Long auteur = admin == null ? null : admin.getId();
        return pharmacies.changerStatut(p.getId(), decision.depuis(), decision.vers(), motif, auteur, maintenant)
                .flatMap(ok -> ok ? pharmacies.findById(p.getId())
                        : Mono.error(new TransitionInterditeException(
                                "Cette officine vient d'être traitée par un autre administrateur : rechargez la page")))
                .flatMap(saved -> (decision == DecisionAgrement.VALIDER ? nommerTitulaire(saved) : Mono.<Void>empty())
                        .then(prevenir(saved, messageStatut(saved, decision, motif)))
                        .thenReturn(saved));
    }

    /**
     * PHA-01 : à la validation, le patient qui a demandé l'ouverture devient titulaire (rôle
     * PHARMACIE, rattaché à l'officine). Un compte déjà rattaché à une autre officine est laissé tel quel.
     */
    private Mono<Void> nommerTitulaire(Pharmacie p) {
        if (p.getDemandeurId() == null) {
            return Mono.empty();
        }
        return utilisateurs.findById(p.getDemandeurId())
                .filter(u -> u.estPatient() && u.getPharmacieId() == null)
                .flatMap(u -> {
                    u.setRole(Role.PHARMACIE);
                    u.setPharmacieId(p.getId());
                    return utilisateurs.save(u);
                })
                .then();
    }

    /** Le personnel rattaché à l'officine, et le demandeur s'il ne l'est pas (encore) : rejet d'une demande. */
    private Mono<Void> prevenir(Pharmacie p, String message) {
        Mono<Void> personnel = notificateur.notifierPharmacie(p.getId(), TypeNotification.COMPTE, message);
        if (p.getDemandeurId() == null) {
            return personnel;
        }
        return personnel.then(utilisateurs.findById(p.getDemandeurId())
                .filter(u -> !u.gere(p.getId()))
                .flatMap(u -> notificateur.notifier(u.getId(), TypeNotification.COMPTE, message)));
    }

    private static String messageStatut(Pharmacie p, DecisionAgrement decision, String motif) {
        String suffixe = motif == null ? "" : " Motif : " + motif;
        return switch (decision) {
            case VALIDER -> "Votre pharmacie « " + p.getNom() + " » a été validée : elle est désormais visible des patients.";
            case ROUVRIR -> "Votre pharmacie « " + p.getNom() + " » est rouverte : elle est de nouveau visible des patients.";
            case SUSPENDRE -> "Votre pharmacie « " + p.getNom() + " » a été suspendue : elle n'apparaît plus aux patients"
                    + " et ne reçoit plus de demandes." + suffixe;
            case REJETER -> "Votre demande d'inscription pour « " + p.getNom() + " » a été rejetée." + suffixe;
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
