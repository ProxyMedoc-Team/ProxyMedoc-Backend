package com.yowyob.proxymedoc.application.service;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.yowyob.proxymedoc.application.port.in.CatalogueUseCase;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.ReservationRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockageFichiersPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.model.FichierEnvoye;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.Stock;
import com.yowyob.proxymedoc.domain.model.TypeFichier;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.service.Texte;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Service
public class CatalogueService implements CatalogueUseCase {

    private final MedicamentRepositoryPort medicaments;
    private final StockRepositoryPort stocks;
    private final PharmacieRepositoryPort pharmacies;
    private final ReservationRepositoryPort reservations;
    private final StockageFichiersPort fichiers;

    public CatalogueService(MedicamentRepositoryPort medicaments, StockRepositoryPort stocks,
                            PharmacieRepositoryPort pharmacies, ReservationRepositoryPort reservations,
                            StockageFichiersPort fichiers) {
        this.medicaments = medicaments;
        this.stocks = stocks;
        this.pharmacies = pharmacies;
        this.reservations = reservations;
        this.fichiers = fichiers;
    }

    @Override
    public Flux<FicheMedicament> catalogue(Long pharmacieId) {
        Flux<Medicament> liste = pharmacieId == null ? medicaments.findAll() : medicaments.findByPharmacieId(pharmacieId);
        return liste.collectList().flatMapMany(meds -> pharmacies
                .findAllById(meds.stream().map(Medicament::getPharmacieId).filter(Objects::nonNull).distinct().toList())
                .collectMap(Pharmacie::getId, Pharmacie::getNom)
                .flatMapMany(noms -> Flux.fromIterable(meds)
                        .map(m -> new FicheMedicament(m, noms.get(m.getPharmacieId())))));
    }

    @Override
    public Mono<FicheMedicament> fiche(Long id) {
        return trouver(id).flatMap(this::avecNomPharmacie);
    }

    @Override
    @Transactional
    public Mono<FicheMedicament> creer(Utilisateur pharmacien, Medicament fiche, Integer quantite, Integer prixUnitaire,
                                       FichierEnvoye photo, FichierEnvoye notice) {
        return pharmacieDe(pharmacien).flatMap(pharmacieId -> {
            Stock.verifierPositifs(quantite, prixUnitaire, null);
            if (fiche.getDenomination() == null || fiche.getDenomination().isBlank()) {
                return Mono.error(new IllegalArgumentException("La dénomination du médicament est requise"));
            }
            fiche.setId(null);
            fiche.setDenomination(fiche.getDenomination().trim());
            fiche.setPharmacieId(pharmacieId);
            if (fiche.getExigeOrdonnance() == null) {
                fiche.setExigeOrdonnance(false);
            }
            Mono<Void> photoStockee = photo == null || photo.estVide() ? Mono.empty()
                    : fichiers.stocker(photo, "medicaments", "images", TypeFichier.IMAGE).doOnNext(fiche::setImageUrl).then();
            Mono<Void> noticeStockee = notice == null || notice.estVide() ? Mono.empty()
                    : fichiers.stocker(notice, "medicaments", "notices", TypeFichier.DOCUMENT).doOnNext(fiche::setNoticeUrl).then();
            return photoStockee.then(noticeStockee)
                    .then(Mono.defer(() -> medicaments.save(fiche)))
                    .flatMap(saved -> {
                        Stock stock = Stock.nouveau(saved.getId(), pharmacieId);
                        stock.mettreAJour(quantite != null ? quantite : 0, prixUnitaire != null ? prixUnitaire : 0, 0);
                        return stocks.save(stock).thenReturn(saved);
                    })
                    .flatMap(this::avecNomPharmacie);
        });
    }

    @Override
    @Transactional
    public Mono<FicheMedicament> modifier(Utilisateur user, Long id, Medicament donnees) {
        return trouver(id)
                .flatMap(existant -> (user != null && user.estAdmin() ? Mono.just(existant) : verifierProprietaire(user, existant)))
                .flatMap(existant -> {
                    existant.setDenomination(donnees.getDenomination());
                    existant.setCategorie(donnees.getCategorie());
                    existant.setDescription(donnees.getDescription());
                    existant.setFormeGalenique(donnees.getFormeGalenique());
                    existant.setDosage(donnees.getDosage());
                    existant.setExigeOrdonnance(donnees.getExigeOrdonnance());
                    existant.setImageUrl(donnees.getImageUrl());
                    existant.setNoticeUrl(donnees.getNoticeUrl());
                    return medicaments.save(existant);
                })
                .flatMap(this::avecNomPharmacie);
    }

    @Override
    @Transactional
    public Mono<Stock> majStock(Utilisateur pharmacien, Long medicamentId, Integer quantite, Integer prixUnitaire,
                                Integer seuilAlerte) {
        return trouver(medicamentId)
                .flatMap(m -> verifierProprietaire(pharmacien, m))
                .flatMap(m -> stocks.findByMedicamentIdAndPharmacieId(m.getId(), m.getPharmacieId())
                        .defaultIfEmpty(Stock.nouveau(m.getId(), m.getPharmacieId())))
                .flatMap(stock -> {
                    stock.mettreAJour(quantite, prixUnitaire, seuilAlerte);
                    return stocks.save(stock);
                });
    }

    @Override
    @Transactional
    public Mono<Void> retirer(Utilisateur pharmacien, Long medicamentId) {
        return trouver(medicamentId)
                .flatMap(m -> verifierProprietaire(pharmacien, m))
                .flatMap(m -> stocks.findByMedicamentIdAndPharmacieId(m.getId(), m.getPharmacieId())
                        .flatMap(stock -> stock.estBloque()
                                ? Mono.error(new IllegalArgumentException("Des réservations actives bloquent "
                                        + stock.quantiteBloquee() + " unité(s) : refusez-les ou attendez leur expiration"))
                                : stocks.delete(stock))
                        // La fiche est gardée si des réservations y font référence (historique).
                        .then(Mono.defer(() -> reservations.existsByMedicamentId(m.getId())))
                        .flatMap(reference -> reference ? Mono.<Void>empty() : medicaments.delete(m)));
    }

    /**
     * Si la saisie contient des mots (hors nombres), on cherche d'abord les dénominations qui
     * contiennent tous ces mots ; sinon, ou à défaut de résultat, dans tous les champs.
     */
    @Override
    public Mono<List<Suggestion>> suggestions(String requete) {
        if (requete == null || requete.isBlank()) {
            return Mono.just(List.of());
        }
        String texte = Texte.normaliser(requete);
        List<String> mots = Stream.of(texte.split("\\s+"))
                .filter(t -> !t.isBlank() && !t.matches(".*\\d.*"))
                .toList();
        return medicaments.findAll().collectList().map(tous -> {
            if (!mots.isEmpty()) {
                List<Medicament> parNom = tous.stream()
                        .filter(m -> mots.stream().allMatch(Texte.normaliser(m.getDenomination())::contains))
                        .toList();
                if (!parNom.isEmpty()) {
                    return distinctes(parNom);
                }
            }
            return distinctes(tous.stream()
                    .filter(m -> Stream.of(m.getDenomination(), m.getCategorie(), m.getDosage(), m.getFormeGalenique())
                            .anyMatch(champ -> Texte.normaliser(champ).contains(texte)))
                    .toList());
        });
    }

    /** Le même médicament existe une fois par pharmacie : les suggestions n'en gardent qu'un exemplaire. */
    private static List<Suggestion> distinctes(List<Medicament> liste) {
        Map<String, Suggestion> parCle = new LinkedHashMap<>();
        liste.stream()
                .sorted(Comparator.comparing(m -> Texte.normaliser(m.getDenomination())))
                .forEach(m -> parCle.putIfAbsent(
                        Texte.normaliser(m.getDenomination()) + "|" + Texte.normaliser(m.getDosage()) + "|"
                                + Texte.normaliser(m.getFormeGalenique()),
                        new Suggestion(m.getId(), m.getDenomination(), m.getCategorie(), m.getDosage(), m.getFormeGalenique())));
        return List.copyOf(parCle.values());
    }

    private Mono<Medicament> trouver(Long id) {
        return medicaments.findById(id).switchIfEmpty(Mono.error(new IntrouvableException("Médicament introuvable")));
    }

    private Mono<FicheMedicament> avecNomPharmacie(Medicament m) {
        if (m.getPharmacieId() == null) {
            return Mono.just(new FicheMedicament(m, null));
        }
        return pharmacies.findById(m.getPharmacieId())
                .map(p -> new FicheMedicament(m, p.getNom()))
                .defaultIfEmpty(new FicheMedicament(m, null));
    }

    private static Mono<Long> pharmacieDe(Utilisateur user) {
        if (user != null && user.getRole() == Role.PHARMACIE && user.getPharmacieId() != null) {
            return Mono.just(user.getPharmacieId());
        }
        return Mono.error(new AccesRefuseException("Réservé aux pharmaciens rattachés à une pharmacie"));
    }

    private static Mono<Medicament> verifierProprietaire(Utilisateur user, Medicament m) {
        return pharmacieDe(user).flatMap(pharmacieId -> Objects.equals(pharmacieId, m.getPharmacieId())
                ? Mono.just(m)
                : Mono.error(new AccesRefuseException("Ce médicament n'appartient pas au catalogue de votre pharmacie")));
    }
}
