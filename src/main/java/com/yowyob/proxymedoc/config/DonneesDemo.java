package com.yowyob.proxymedoc.config;

import java.time.LocalDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.application.port.out.HorairesRepositoryPort;
import com.yowyob.proxymedoc.application.service.GestionStock;
import com.yowyob.proxymedoc.domain.model.PlageHoraire;
import com.yowyob.proxymedoc.domain.model.MouvementStock;
import com.yowyob.proxymedoc.domain.model.Stock;
import com.yowyob.proxymedoc.domain.model.TypeMouvement;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Données de démonstration reprises de l'ancien backend (DataLoader) : 4 pharmacies validées de
 * Yaoundé et leur catalogue. Active seulement si DEMO_DATA_ENABLED=true ; sans effet sur ce qui
 * existe déjà (recherche par nom). Le compte admin n'est plus créé ici : voir ADMIN_EMAILS.
 */
@Component
@ConditionalOnProperty(name = "app.demo-data.enabled", havingValue = "true")
public class DonneesDemo implements ApplicationRunner {

    private static final Logger LOGGER = LoggerFactory.getLogger(DonneesDemo.class);

    private record Fiche(String denomination, String categorie, String description, String forme, String dosage) {
    }

    private record Offre(Fiche fiche, int quantite, int prix, int seuil) {
    }

    private record Officine(String nom, String adresse, double lat, double lon, String telephone, String horaires,
                            boolean garde, List<Offre> offres) {
    }

    private static final Fiche AMOXICILLINE = new Fiche("Amoxicilline", "antibiotique", "Antibiotique standard.", "comprime", "250mg");
    private static final Fiche PARACETAMOL = new Fiche("Paracétamol", "analgesique", "Analgesique courant.", "comprime", "500mg");
    private static final Fiche IBUPROFENE = new Fiche("Ibuprofène", "anti-inflammatoire", "Anti-inflammatoire et antalgique.", "comprime", "400mg");
    private static final Fiche VITAMINE_C = new Fiche("Vitamine C", "vitamine", "Complément nutritionnel.", "gélule", "1000mg");
    private static final Fiche OMEPRAZOLE = new Fiche("Oméprazole", "gastro-entérologique", "Traitement contre les brûlures d’estomac.", "comprime", "20mg");

    // Coordonnées, adresses et téléphones repris de l'ancien backend (Google Places, 25/07/2026).
    // « De garde » est une valeur de démonstration.
    private static final List<Officine> OFFICINES = List.of(
            new Officine("Pharmacie du Palais", "Etoudi, Yaoundé", 3.9137422, 11.5255433, "+237 2 22 21 22 58",
                    "Lun-Sam: 08h-21h, Dim: Fermé", true, List.of(
                    new Offre(AMOXICILLINE, 30, 900, 5), new Offre(PARACETAMOL, 100, 250, 10),
                    new Offre(IBUPROFENE, 40, 1800, 6), new Offre(VITAMINE_C, 25, 3000, 8))),
            new Officine("Pharmacie Centrale", "Joseph Tchooungui Akoa, Yaoundé", 3.8480236, 11.5020133, "+237 677 654 321",
                    "Lun-Sam: 07h-23h", true, List.of(
                    new Offre(AMOXICILLINE, 45, 1050, 5), new Offre(PARACETAMOL, 90, 280, 10),
                    new Offre(IBUPROFENE, 35, 1900, 6), new Offre(OMEPRAZOLE, 20, 2200, 4))),
            new Officine("Pharmacie de la Concorde", "Nouvelle Route Omnisport, Yaoundé", 3.8843536, 11.5391478, "+237 690 456 789",
                    "Tous les jours: 08h-20h", false, List.of(
                    new Offre(AMOXICILLINE, 35, 950, 5), new Offre(PARACETAMOL, 110, 270, 10),
                    new Offre(VITAMINE_C, 30, 3100, 8), new Offre(OMEPRAZOLE, 25, 2400, 4))),
            new Officine("Pharmacie des Nations", "Rue Albert Ateba Ebe, Nlongkak, Yaoundé", 3.8878021, 11.5216213, "+237 2 22 20 93 58",
                    "Ouvert 24h/24", true, List.of(
                    new Offre(AMOXICILLINE, 50, 1100, 5), new Offre(PARACETAMOL, 80, 300, 10),
                    new Offre(IBUPROFENE, 30, 2000, 6), new Offre(VITAMINE_C, 28, 3200, 8),
                    new Offre(OMEPRAZOLE, 22, 2600, 4))));

    private final PharmacieRepositoryPort pharmacies;
    private final MedicamentRepositoryPort medicaments;
    private final StockRepositoryPort stocks;
    private final GestionStock gestion;
    private final HorairesRepositoryPort horaires;

    public DonneesDemo(PharmacieRepositoryPort pharmacies, MedicamentRepositoryPort medicaments, StockRepositoryPort stocks,
                       GestionStock gestion, HorairesRepositoryPort horaires) {
        this.horaires = horaires;
        this.pharmacies = pharmacies;
        this.medicaments = medicaments;
        this.stocks = stocks;
        this.gestion = gestion;
    }

    @Override
    public void run(ApplicationArguments args) {
        Long crees = Flux.fromIterable(OFFICINES)
                .concatMap(this::officine)
                .reduce(0L, Long::sum)
                .block();
        LOGGER.info("Données de démonstration : {} médicament(s) ajouté(s)", crees);
    }

    private Mono<Long> officine(Officine o) {
        return pharmacies.findAll()
                .filter(p -> o.nom().equalsIgnoreCase(p.getNom()))
                .next()
                .switchIfEmpty(Mono.defer(() -> pharmacies.save(pharmacie(o))))
                .flatMap(p -> semaine(p.getId(), o.horaires())
                        .then(Flux.fromIterable(o.offres()).concatMap(offre -> offre(p.getId(), offre)).count()));
    }

    /** PHA-04 : horaires structurés équivalents au texte de démonstration (si l'officine n'en a pas). */
    private Mono<Void> semaine(Long pharmacieId, String texte) {
        record Plage(int premier, int dernier, java.time.LocalTime ouverture, java.time.LocalTime fermeture) {
        }
        java.time.LocalTime h8 = java.time.LocalTime.of(8, 0);
        Plage plage = switch (texte) {
            case "Lun-Sam: 08h-21h, Dim: Fermé" -> new Plage(1, 6, h8, java.time.LocalTime.of(21, 0));
            case "Lun-Sam: 07h-23h" -> new Plage(1, 6, java.time.LocalTime.of(7, 0), java.time.LocalTime.of(23, 0));
            case "Ouvert 24h/24" -> new Plage(1, 7, java.time.LocalTime.MIDNIGHT, java.time.LocalTime.of(23, 59));
            default -> new Plage(1, 7, h8, java.time.LocalTime.of(20, 0));
        };
        List<PlageHoraire> liste = java.util.stream.IntStream.rangeClosed(plage.premier(), plage.dernier())
                .mapToObj(j -> PlageHoraire.de(pharmacieId, j, plage.ouverture(), plage.fermeture()))
                .toList();
        return horaires.plages(pharmacieId).hasElements()
                .flatMap(existe -> existe ? Mono.empty() : horaires.remplacerPlages(pharmacieId, liste).then());
    }

    private static Pharmacie pharmacie(Officine o) {
        Pharmacie p = new Pharmacie();
        p.setNom(o.nom());
        p.setAdresse(o.adresse());
        p.setVille("Yaoundé");
        p.setLatitude(o.lat());
        p.setLongitude(o.lon());
        p.setTelephone(o.telephone());
        p.setHoraires(o.horaires());
        p.setEstDeGarde(o.garde());
        p.setStatut(StatutPharmacie.VALIDEE);
        p.setDateCreation(LocalDateTime.now());
        return p;
    }

    /** Émet le médicament s'il vient d'être créé, rien s'il existait déjà. */
    private Mono<Medicament> offre(Long pharmacieId, Offre offre) {
        Fiche f = offre.fiche();
        return medicaments.findByPharmacieId(pharmacieId)
                .any(m -> f.denomination().equalsIgnoreCase(m.getDenomination()))
                .flatMap(existe -> existe ? Mono.<Medicament>empty() : Mono.defer(() -> {
                    Medicament m = new Medicament();
                    m.setPharmacieId(pharmacieId);
                    m.setDenomination(f.denomination());
                    m.setCategorie(f.categorie());
                    m.setDescription(f.description());
                    m.setFormeGalenique(f.forme());
                    m.setDosage(f.dosage());
                    m.setExigeOrdonnance(false);
                    return medicaments.save(m).flatMap(saved -> {
                        Stock s = Stock.nouveau(saved.getId(), pharmacieId);
                        s.modifierOffre((long) offre.prix(), null, null, offre.seuil());
                        // Démonstration : comprimés et gélules, vendus à la boîte.
                        s.definirUniteVente("boîte");
                        // Bloc 2 : le stock initial passe par un mouvement, comme tout changement de stock.
                        return stocks.save(s)
                                .flatMap(st -> gestion.appliquer(st, saved, MouvementStock.Demande.de(TypeMouvement.ENTREE,
                                        offre.quantite(), "Données de démonstration"), null))
                                .thenReturn(saved);
                    });
                }));
    }
}
