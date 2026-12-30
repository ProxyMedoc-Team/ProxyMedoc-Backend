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
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockageFichiersPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.model.FichierEnvoye;
import com.yowyob.proxymedoc.domain.model.CleProduit;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.MouvementStock;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.Stock;
import com.yowyob.proxymedoc.domain.model.TypeFichier;
import com.yowyob.proxymedoc.domain.model.TypeMouvement;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.service.Texte;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Service
public class CatalogueService implements CatalogueUseCase {

    private final MedicamentRepositoryPort medicaments;
    private final StockRepositoryPort stocks;
    private final PharmacieRepositoryPort pharmacies;
    private final StockageFichiersPort fichiers;
    private final GestionStock gestion;
    private final AuditMetier audit;

    public CatalogueService(MedicamentRepositoryPort medicaments, StockRepositoryPort stocks,
                            PharmacieRepositoryPort pharmacies, StockageFichiersPort fichiers, GestionStock gestion, AuditMetier audit) {
        this.audit = audit;
        this.medicaments = medicaments;
        this.stocks = stocks;
        this.pharmacies = pharmacies;
        this.fichiers = fichiers;
        this.gestion = gestion;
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
            if (quantite != null && quantite < 0) {
                return Mono.error(new IllegalArgumentException("La quantité doit être >= 0"));
            }
            Long prix = prixUnitaire == null ? null : prixUnitaire.longValue();
            Stock.verifierPrix(prix);
            OffreService.verifierFiche(fiche);
            fiche.setId(null);
            fiche.setPharmacieId(pharmacieId);
            Mono<Void> photoStockee = photo == null || photo.estVide() ? Mono.empty()
                    : fichiers.stocker(photo, "medicaments", "images", TypeFichier.IMAGE).doOnNext(fiche::setImageUrl).then();
            Mono<Void> noticeStockee = notice == null || notice.estVide() ? Mono.empty()
                    : fichiers.stocker(notice, "medicaments", "notices", TypeFichier.DOCUMENT).doOnNext(fiche::setNoticeUrl).then();
            return OffreService.verifierUnique(medicaments, pharmacieId, fiche)
                    .then(photoStockee).then(noticeStockee)
                    .then(Mono.defer(() -> medicaments.save(fiche)))
                    .flatMap(saved -> {
                        Stock stock = Stock.nouveau(saved.getId(), pharmacieId);
                        stock.modifierOffre(prix != null ? prix : 0L, null, null, null);
                        return stocks.save(stock)
                                .flatMap(s -> quantite == null || quantite == 0 ? Mono.just(s)
                                        : gestion.appliquer(s, saved, MouvementStock.Demande.de(TypeMouvement.ENTREE,
                                                quantite, "Stock initial"), pharmacien))
                                .thenReturn(saved);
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
                    return OffreService.verifierUnique(medicaments, existant.getPharmacieId(), existant)
                            .then(Mono.defer(() -> medicaments.save(existant)));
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
                        // Sans offre : créée INACTIVE (jamais une offre active en douce, voir Stock.nouveauInactif).
                        .switchIfEmpty(Mono.fromSupplier(() -> Stock.nouveauInactif(m.getId(), m.getPharmacieId()))))
                .flatMap(stock -> {
                    // Ancienne route : prix et seuil changent l'offre ; une quantité absolue devient un
                    // inventaire (mouvement historisé), refusé s'il descend sous le stock réservé.
                    if (quantite != null && quantite < 0) {
                        return Mono.error(new IllegalArgumentException("La quantité doit être >= 0"));
                    }
                    stock.modifierOffre(prixUnitaire == null ? null : prixUnitaire.longValue(), null, null, seuilAlerte);
                    Mono<Stock> offre = stocks.save(stock);
                    if (quantite == null || quantite == stock.physique()) {
                        return offre;
                    }
                    return offre.flatMap(s -> medicaments.findById(s.getMedicamentId())
                            .flatMap(m -> gestion.appliquer(s, m, MouvementStock.Demande.de(TypeMouvement.INVENTAIRE,
                                    quantite, "Mise à jour du stock (PUT /api/medicaments/{id}/stock)"), pharmacien))
                            .map(GestionStock.Applique::stock));
                });
    }

    @Override
    @Transactional
    public Mono<Void> retirer(Utilisateur pharmacien, Long medicamentId) {
        return trouver(medicamentId)
                .flatMap(m -> verifierProprietaire(pharmacien, m))
                // STK-05 : l'offre est désactivée, jamais supprimée (réservations, reçus et mouvements restent).
                .flatMap(m -> stocks.findByMedicamentIdAndPharmacieId(m.getId(), m.getPharmacieId())
                        .flatMap(s -> {
                            s.desactiver();
                            return stocks.save(s);
                        })
                        .flatMap(s -> audit.enregistrer(pharmacien, "OFFICINE", s.getPharmacieId(), "OFFRE",
                                s.getId(), "OFFRE_RETIREE", null, "INACTIVE"))
                        .then());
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
        Map<CleProduit, Suggestion> parCle = new LinkedHashMap<>();
        liste.stream()
                .sorted(Comparator.comparing(m -> Texte.normaliser(m.getDenomination())))
                .forEach(m -> parCle.putIfAbsent(CleProduit.de(m),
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
        return ControleAcces.exigerOfficine(user, "gérer le catalogue");
    }

    /** IDN-07 : le médicament d'une autre officine répond 404 (refus journalisé). */
    private static Mono<Medicament> verifierProprietaire(Utilisateur user, Medicament m) {
        return pharmacieDe(user).flatMap(pharmacieId -> ControleAcces.exigerAcces(Mono.just(m), user,
                (u, med) -> Objects.equals(pharmacieId, med.getPharmacieId()), "modifier le catalogue", "Médicament"));
    }
}
