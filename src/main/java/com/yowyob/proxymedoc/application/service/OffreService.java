package com.yowyob.proxymedoc.application.service;

import com.yowyob.proxymedoc.domain.model.Tri;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.yowyob.proxymedoc.application.port.in.OffresUseCase;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.MouvementStockRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.model.CleProduit;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.MouvementStock;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.Stock;
import com.yowyob.proxymedoc.domain.model.TypeMouvement;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.service.Texte;
import reactor.core.publisher.Mono;

@Service
public class OffreService implements OffresUseCase {

    private static final int DENOMINATION_MAX = 255;

    private final MedicamentRepositoryPort medicaments;
    private final StockRepositoryPort stocks;
    private final MouvementStockRepositoryPort mouvements;
    private final PharmacieRepositoryPort pharmacies;
    private final GestionStock gestion;
    private final AuditMetier audit;

    public OffreService(MedicamentRepositoryPort medicaments, StockRepositoryPort stocks,
                        MouvementStockRepositoryPort mouvements, PharmacieRepositoryPort pharmacies, GestionStock gestion, AuditMetier audit) {
        this.audit = audit;
        this.medicaments = medicaments;
        this.stocks = stocks;
        this.mouvements = mouvements;
        this.pharmacies = pharmacies;
        this.gestion = gestion;
    }

    @Override
    public Mono<Page<OffreDetaillee>> mesOffres(Utilisateur pharmacien, String q, String etat, Boolean sousSeuil,
                                                Pagination pagination) {
        Predicate<Stock> parEtat = switch (etat == null || etat.isBlank() ? "actives" : etat.trim().toLowerCase(Locale.ROOT)) {
            case "actives" -> Stock::estActive;
            case "inactives" -> s -> !s.estActive();
            case "toutes" -> s -> true;
            default -> throw new IllegalArgumentException("etat doit valoir actives, inactives ou toutes");
        };
        String texte = Texte.normaliser(q);
        return pharmacieDe(pharmacien)
                .flatMap(this::catalogue)
                .map(liste -> {
                    List<OffreDetaillee> filtrees = liste.stream()
                            .filter(o -> parEtat.test(o.stock()))
                            .filter(o -> !Boolean.TRUE.equals(sousSeuil) || aReapprovisionner(o.stock()))
                            .filter(o -> texte.isEmpty() || correspond(o.medicament(), texte))
                            .sorted(ordre(pagination.tri()))
                            .toList();
                    int debut = (int) Math.min(pagination.decalage(), filtrees.size());
                    int fin = Math.min(debut + pagination.taille(), filtrees.size());
                    return new Page<>(filtrees.subList(debut, fin), pagination.page(), pagination.taille(), filtrees.size());
                });
    }

    @Override
    public Mono<OffreDetaillee> monOffre(Utilisateur pharmacien, Long medicamentId) {
        return offreDe(pharmacien, medicamentId, false);
    }

    @Override
    @Transactional
    public Mono<OffreDetaillee> creer(Utilisateur pharmacien, NouvelleOffre n) {
        return pharmacieDe(pharmacien).flatMap(pharmacieId -> {
            Medicament fiche = n.fiche();
            verifierFiche(fiche);
            if (n.prix() == null) {
                return Mono.error(new IllegalArgumentException("Le prix est requis (FCFA entiers)"));
            }
            Stock.verifierPrix(n.prix());
            int initiale = n.quantiteInitiale() == null ? 0 : n.quantiteInitiale();
            if (initiale < 0) {
                return Mono.error(new IllegalArgumentException("La quantité initiale doit être >= 0"));
            }
            fiche.setId(null);
            fiche.setPharmacieId(pharmacieId);
            return verifierUnique(medicaments, pharmacieId, fiche)
                    .then(Mono.defer(() -> medicaments.save(fiche)))
                    .flatMap(med -> {
                        Stock stock = Stock.nouveau(med.getId(), pharmacieId);
                        stock.modifierOffre(n.prix(), n.publiee(), n.delivrable(), n.seuilAlerte());
                        stock.definirUniteVente(n.uniteVente());
                        return stocks.save(stock).flatMap(saved -> initiale == 0
                                ? Mono.just(new OffreDetaillee(med, saved))
                                : gestion.appliquer(saved, med,
                                                MouvementStock.Demande.de(TypeMouvement.ENTREE, initiale, "Stock initial"),
                                                pharmacien)
                                        .map(a -> new OffreDetaillee(med, a.stock())));
                    });
        });
    }

    @Override
    @Transactional
    public Mono<OffreDetaillee> modifier(Utilisateur pharmacien, Long medicamentId, ModificationOffre m) {
        if (m == null || (m.prix() == null && m.publiee() == null && m.delivrable() == null && m.seuilAlerte() == null
                && m.uniteVente() == null)) {
            return Mono.error(new IllegalArgumentException("Rien à modifier (prix, publiee, delivrable, seuilAlerte, uniteVente)"));
        }
        return offreDe(pharmacien, medicamentId, true).flatMap(o -> {
            o.stock().modifierOffre(m.prix(), m.publiee(), m.delivrable(), m.seuilAlerte());
            o.stock().definirUniteVente(m.uniteVente());
            return stocks.save(o.stock()).map(s -> new OffreDetaillee(o.medicament(), s));
        });
    }

    @Override
    @Transactional
    public Mono<OffreDetaillee> desactiver(Utilisateur pharmacien, Long medicamentId) {
        return offreDe(pharmacien, medicamentId, false).flatMap(o -> {
            o.stock().desactiver();
            return stocks.save(o.stock())
                    .flatMap(s -> auditerActivation(pharmacien, s, "OFFRE_DESACTIVEE", "ACTIVE", "INACTIVE")
                            .thenReturn(new OffreDetaillee(o.medicament(), s)));
        });
    }

    @Override
    @Transactional
    public Mono<OffreDetaillee> reactiver(Utilisateur pharmacien, Long medicamentId) {
        return offreDe(pharmacien, medicamentId, true).flatMap(o -> {
            o.stock().reactiver();
            return stocks.save(o.stock())
                    .flatMap(s -> auditerActivation(pharmacien, s, "OFFRE_REACTIVEE", "INACTIVE", "ACTIVE")
                            .thenReturn(new OffreDetaillee(o.medicament(), s)));
        });
    }

    /** AUD-01 : l'activation d'une offre change ce que les patients peuvent réserver. */
    private Mono<Void> auditerActivation(Utilisateur pharmacien, Stock s, String action, String avant, String apres) {
        return audit.enregistrer(pharmacien, "OFFICINE", s.getPharmacieId(), "OFFRE", s.getId(), action, avant, apres);
    }

    @Override
    @Transactional
    public Mono<ResultatMouvement> mouvement(Utilisateur pharmacien, Long medicamentId, TypeMouvement type,
                                             Integer quantite, String motif) {
        MouvementStock.Demande demande;
        try {
            demande = MouvementStock.Demande.de(type, quantite, motif);
        } catch (IllegalArgumentException e) {
            return Mono.error(e);
        }
        return offreDe(pharmacien, medicamentId, true)
                .flatMap(o -> gestion.appliquer(o.stock(), o.medicament(), demande, pharmacien)
                        .map(a -> new ResultatMouvement(a.mouvement(), new OffreDetaillee(o.medicament(), a.stock()),
                                a.alerte())));
    }

    @Override
    public Mono<Page<MouvementStock>> mouvements(Utilisateur pharmacien, Long medicamentId, Pagination pagination) {
        return offreDe(pharmacien, medicamentId, false).flatMap(o -> mouvements.parStock(o.stock().getId(), pagination));
    }

    @Override
    public Mono<List<OffreDetaillee>> alertes(Utilisateur pharmacien) {
        return pharmacieDe(pharmacien).flatMap(this::catalogue)
                .map(liste -> liste.stream()
                        .filter(o -> o.stock().estActive() && aReapprovisionner(o.stock()))
                        .sorted(Comparator.comparingInt((OffreDetaillee o) -> o.stock().disponible())
                                .thenComparing(o -> Texte.normaliser(o.medicament().getDenomination())))
                        .toList());
    }

    @Override
    public Mono<List<OffreDetaillee>> offresPubliques(Long pharmacieId) {
        return pharmacies.findById(pharmacieId)
                .filter(Pharmacie::estValidee)
                .switchIfEmpty(Mono.error(new IntrouvableException("Pharmacie introuvable")))
                .flatMap(p -> catalogue(p.getId()))
                .map(liste -> liste.stream().filter(o -> o.stock().estVisibleDuPublic()).toList());
    }

    // ------------------------------------------------------------------ outils

    /** TEC-02 : ?tri=denomination (défaut), disponible ou prix ; égalités départagées par dénomination. */
    static Comparator<OffreDetaillee> ordre(Tri tri) {
        Comparator<OffreDetaillee> parNom = Comparator.comparing((OffreDetaillee o) -> Texte.normaliser(o.medicament().getDenomination()))
                .thenComparing(o -> o.medicament().getId());
        if (tri == null) {
            return parNom;
        }
        Comparator<OffreDetaillee> principal = switch (tri.champ()) {
            case "disponible" -> Comparator.comparingInt((OffreDetaillee o) -> o.stock().disponible());
            case "prix" -> Comparator.comparing((OffreDetaillee o) -> o.stock().getPrixUnitaire(),
                    Comparator.nullsLast(Comparator.<Integer>naturalOrder()));
            default -> parNom;
        };
        return (tri.descendant() ? principal.reversed() : principal).thenComparing(parNom);
    }

    /** Catalogue complet de l'officine (offres actives ou non), trié par dénomination. */
    private Mono<List<OffreDetaillee>> catalogue(Long pharmacieId) {
        return Mono.zip(medicaments.findByPharmacieId(pharmacieId).collectMap(Medicament::getId),
                        stocks.findByPharmacieId(pharmacieId).collectList())
                .map(t -> {
                    Map<Long, Medicament> parId = t.getT1();
                    return t.getT2().stream()
                            .filter(s -> parId.containsKey(s.getMedicamentId()))
                            .map(s -> new OffreDetaillee(parId.get(s.getMedicamentId()), s))
                            .sorted(Comparator.comparing((OffreDetaillee o) -> Texte.normaliser(o.medicament().getDenomination()))
                                    .thenComparing(o -> o.medicament().getId()))
                            .toList();
                });
    }

    /**
     * IDN-07 : l'offre d'une autre officine répond 404 (refus journalisé). Une fiche du catalogue sans
     * offre : une lecture (ou une désactivation) répond 404 et ne crée jamais rien ; une écriture
     * explicite ({@code creerSiAbsente} : prix, mouvement, réactivation) crée l'offre INACTIVE, que
     * seule la réactivation rend visible et réservable.
     */
    private Mono<OffreDetaillee> offreDe(Utilisateur pharmacien, Long medicamentId, boolean creerSiAbsente) {
        return pharmacieDe(pharmacien).flatMap(pharmacieId -> ControleAcces.exigerAcces(medicaments.findById(medicamentId),
                        pharmacien, (u, m) -> Objects.equals(m.getPharmacieId(), pharmacieId), "gérer une offre", "Offre")
                .flatMap(m -> stocks.findByMedicamentIdAndPharmacieId(m.getId(), pharmacieId)
                        .switchIfEmpty(Mono.defer(() -> creerSiAbsente
                                ? stocks.save(Stock.nouveauInactif(m.getId(), pharmacieId))
                                : Mono.error(new IntrouvableException("Aucune offre pour ce médicament"))))
                        .map(s -> new OffreDetaillee(m, s))));
    }

    static boolean aReapprovisionner(Stock s) {
        return s.disponible() == 0 || s.estSousSeuil();
    }

    private static boolean correspond(Medicament m, String texte) {
        return Stream.of(m.getDenomination(), m.getCategorie(), m.getDosage(), m.getFormeGalenique())
                .anyMatch(c -> Texte.normaliser(c).contains(texte));
    }

    /**
     * Un produit n'existe qu'une fois par catalogue, au sens de {@link CleProduit}. La fiche elle-même
     * (même id) est ignorée, pour qu'une modification ne se prenne pas pour un doublon.
     */
    static Mono<Void> verifierUnique(MedicamentRepositoryPort medicaments, Long pharmacieId, Medicament fiche) {
        return medicaments.findByPharmacieId(pharmacieId)
                .filter(m -> fiche.getId() == null || !fiche.getId().equals(m.getId()))
                .any(m -> memeProduit(m, fiche))
                .flatMap(doublon -> doublon
                        ? Mono.error(new IllegalArgumentException(
                                "Ce produit (dénomination, dosage, forme) existe déjà dans votre catalogue"))
                        : Mono.<Void>empty());
    }

    /** Même produit au sens de {@link CleProduit} (dénomination, dosage, forme normalisés). */
    static boolean memeProduit(Medicament a, Medicament b) {
        return CleProduit.de(a).equals(CleProduit.de(b));
    }

    static void verifierFiche(Medicament fiche) {
        if (fiche == null || fiche.getDenomination() == null || fiche.getDenomination().isBlank()) {
            throw new IllegalArgumentException("La dénomination du médicament est requise");
        }
        fiche.setDenomination(fiche.getDenomination().trim());
        if (fiche.getDenomination().length() > DENOMINATION_MAX) {
            throw new IllegalArgumentException("La dénomination ne doit pas dépasser " + DENOMINATION_MAX + " caractères");
        }
        if (fiche.getExigeOrdonnance() == null) {
            fiche.setExigeOrdonnance(false);
        }
    }

    /** Officine du pharmacien (IDN-07 : membre actif d'une officine), sinon 403. */
    static Mono<Long> pharmacieDe(Utilisateur user) {
        return ControleAcces.exigerOfficine(user, "gérer l'officine");
    }
}
