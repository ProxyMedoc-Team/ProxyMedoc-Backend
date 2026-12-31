package com.yowyob.proxymedoc.adapter.out.persistence;

import static com.yowyob.proxymedoc.domain.model.Fixtures.medicament;
import static com.yowyob.proxymedoc.domain.model.Fixtures.patient;
import static com.yowyob.proxymedoc.domain.model.Fixtures.pharmacie;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;
import com.yowyob.proxymedoc.application.port.in.ReservationsUseCase;
import com.yowyob.proxymedoc.application.port.out.*;
import com.yowyob.proxymedoc.application.service.CreationReservationService;
import com.yowyob.proxymedoc.domain.model.*;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Bloc 4 sur un vrai PostgreSQL. Ignoré sans Docker. */
@EnabledIf("dockerDisponible")
@SpringBootTest(properties = {
        "app.security.kernel-jwks-uri=http://localhost:9/jwks.json",
        "app.dev-auth.enabled=false",
        "app.demo-data.enabled=false",
        "app.evenements.distribution.enabled=false",
})
class Bloc4PostgresTest {

    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");

    static boolean dockerDisponible() {
        return DockerClientFactory.instance().isDockerAvailable();
    }

    @DynamicPropertySource
    static void base(DynamicPropertyRegistry registry) {
        POSTGRES.start();
        String hote = POSTGRES.getHost() + ":" + POSTGRES.getFirstMappedPort() + "/" + POSTGRES.getDatabaseName();
        registry.add("spring.r2dbc.url", () -> "r2dbc:postgresql://" + hote);
        registry.add("spring.r2dbc.username", POSTGRES::getUsername);
        registry.add("spring.r2dbc.password", POSTGRES::getPassword);
        registry.add("spring.liquibase.url", POSTGRES::getJdbcUrl);
        registry.add("spring.liquibase.user", POSTGRES::getUsername);
        registry.add("spring.liquibase.password", POSTGRES::getPassword);
    }

    @Autowired private PharmacieRepositoryPort pharmacies;
    @Autowired private UtilisateurRepositoryPort utilisateurs;
    @Autowired private MedicamentRepositoryPort medicaments;
    @Autowired private StockRepositoryPort stocks;
    @Autowired private LigneReservationRepositoryPort lignes;
    @Autowired private HistoriqueReservationPort historique;
    @Autowired private CreationReservationService creation;
    @Autowired private ReservationsUseCase reservations;
    @Autowired private RecuRepositoryPort recus;
    @Autowired private RecusPort lectureRecus;
    @Autowired private NumeroRecu numeros;
    @Autowired private DatabaseClient db;

    private Pharmacie officine;
    private Utilisateur client;
    private Medicament produit;

    @BeforeEach
    void donnees() {
        Pharmacie p = pharmacie(0, StatutPharmacie.VALIDEE);
        p.setId(null);
        officine = pharmacies.save(p).block();
        client = compte();
        Medicament m = medicament(0, officine.getId(), "Amoxicilline", "500 mg");
        m.setId(null);
        produit = medicaments.save(m).block();
    }

    private Utilisateur compte() {
        Utilisateur u = patient(0);
        u.setId(null);
        String unique = UUID.randomUUID().toString();
        u.setKernelSubject(unique);
        u.setEmail(unique + "@test.cm");
        return utilisateurs.save(u).block();
    }

    private void enStock(int quantite) {
        Stock s = stocks.save(Stock.nouveau(produit.getId(), officine.getId())).block();
        stocks.appliquerMouvement(s.getId(), quantite, null).block();
    }

    private int bloque() {
        return db.sql("SELECT quantite_bloquee FROM stock WHERE medicament_id = :m")
                .bind("m", produit.getId())
                .map(row -> row.get("quantite_bloquee", Integer.class))
                .one().block();
    }

    private Mono<Reservation> reserver(Utilisateur qui, int quantite) {
        return creation.creer(qui, new DemandeReservation(officine.getId(),
                List.of(new DemandeReservation.Ligne(produit.getId(), quantite, null)),
                LocalDate.now().plusDays(3), null));
    }

    @Test
    void deuxReservationsDeLaDerniereBoiteUneSeuleReussit() {
        enStock(1);

        List<Boolean> resultats = Flux.merge(
                        reserver(client, 1).map(r -> true).onErrorResume(e -> Mono.just(false)),
                        reserver(compte(), 1).map(r -> true).onErrorResume(e -> Mono.just(false)))
                .collectList().block();

        assertThat(resultats).containsExactlyInAnyOrder(true, false);
        assertThat(bloque()).isEqualTo(1);
    }

    @Test
    void laLigneEtLHistoriqueSontRelus() {
        enStock(5);
        Reservation r = reserver(client, 2).block();

        assertThat(lignes.parReservation(r.getId()).collectList().block())
                .singleElement()
                .satisfies(l -> assertThat(l.getQuantite()).isEqualTo(2));
        assertThat(historique.parReservation(r.getId()).collectList().block()).hasSize(1);
    }

    @Test
    void uneAnnulationNeLibereLeStockQuUneFois() {
        enStock(5);
        reserver(compte(), 1).block();
        Reservation r = reserver(client, 2).block();

        reservations.changerStatut(r.getId(), client, StatutReservation.ANNULEE, null).block();
        Boolean refusee = reservations.changerStatut(r.getId(), client, StatutReservation.ANNULEE, null)
                .map(x -> false)
                .onErrorResume(e -> Mono.just(true))
                .block();

        assertThat(refusee).isTrue();
        assertThat(bloque()).isEqualTo(1);
    }

    @Test
    void lesNumerosDeRecuSimultanesSontTousDifferents() {
        List<String> obtenus = Flux.range(0, 20)
                .flatMap(i -> numeros.suivant(officine.getId(), 2026))
                .collectList().block();

        assertThat(obtenus).hasSize(20).doesNotHaveDuplicates();
    }

    @Test
    void unRecuEstEnregistrePuisRelu() {
        enStock(5);
        Reservation r = reserver(client, 2).block();
        Reglement reglement = new Reglement(1000, ModeReglement.ESPECES, null, client.getId(), LocalDateTime.now());

        String numero = recus.emettre(new RecuRepositoryPort.Nouveau(r.getId(), officine.getId(), officine.getNom(),
                client.getId(), null, reglement,
                List.of(new RecuRepositoryPort.Ligne("Amoxicilline", "boîte", 2, 500)))).block();

        assertThat(lectureRecus.duPatient(client.getId()).collectList().block())
                .singleElement()
                .satisfies(l -> {
                    assertThat(l.toString()).contains(numero);
                    assertThat(l.toString()).contains("Amoxicilline");
                });
    }

    @Autowired private com.yowyob.proxymedoc.application.service.DecisionReservationService decisions;
    @Autowired private com.yowyob.proxymedoc.application.service.AnnulationReservationService annulations;

    @Test
    void leRefusLibereLeStock() {
        enStock(5);
        Reservation r = reserver(client, 2).block();
        Utilisateur pharmacien = com.yowyob.proxymedoc.domain.model.Fixtures.pharmacien(0, officine.getId());
        pharmacien.setId(null);
        String unique = UUID.randomUUID().toString();
        pharmacien.setKernelSubject(unique);
        pharmacien.setEmail(unique + "@test.cm");

        decisions.refuser(r.getId(), utilisateurs.save(pharmacien).block(), "Rupture").block();

        assertThat(bloque()).isZero();
    }

    @Test
    void uneOrdonnanceCloseAnnuleLaReservationUneSeuleFois() {
        enStock(5);
        reserver(compte(), 1).block();
        Reservation r = reserver(client, 2).block();
        UUID ordonnance = UUID.randomUUID();
        db.sql("INSERT INTO prescription (id, medecin_id, patient_id, statut, date_creation) "
                        + "VALUES (:id, :medecin, :patient, 'BROUILLON', now())")
                .bind("id", ordonnance)
                .bind("medecin", compte().getId())
                .bind("patient", client.getId())
                .then().block();
        db.sql("UPDATE reservation SET prescription_id = :p WHERE id = :id")
                .bind("p", ordonnance)
                .bind("id", r.getId())
                .then().block();
        var evenement = new com.yowyob.proxymedoc.domain.model.evenement.EvenementSortant(1L,
                "PrescriptionCloturee",
                new PrescriptionCloturee(ordonnance, StatutPrescription.ANNULEE, null, "ORD-TEST", client.getId()), 0);

        annulations.recevoir(evenement).block();
        annulations.recevoir(evenement).block();

        assertThat(bloque()).isEqualTo(1);
        assertThat(historique.parReservation(r.getId()).collectList().block()).hasSize(2);
    }

    @Test
    void uneExpirationLibereLeStockUneSeuleFois() {
        enStock(5);
        reserver(compte(), 1).block();
        Reservation r = reserver(client, 2).block();
        db.sql("UPDATE reservation SET date_expiration = :hier WHERE id = :id")
                .bind("hier", LocalDate.now().minusDays(1))
                .bind("id", r.getId())
                .then().block();

        reservations.expirerEchues().block();
        reservations.expirerEchues().block();
        Boolean refusee = reservations.changerStatut(r.getId(), client, StatutReservation.ANNULEE, null)
                .map(x -> false)
                .onErrorResume(e -> Mono.just(true))
                .block();

        assertThat(refusee).isTrue();
        assertThat(bloque()).isEqualTo(1);
        assertThat(historique.parReservation(r.getId()).collectList().block()).hasSize(2);
    }

    @Autowired private com.yowyob.proxymedoc.application.service.ExpirationRetraitService retraits;

    @Test
    void uneReservationPreteNonRetireeSousDeuxHeuresEstExpiree() {
        enStock(5);
        Reservation r = reserver(client, 2).block();
        db.sql("UPDATE reservation SET statut = 'PRETE', expire_le = :passe WHERE id = :id")
                .bind("passe", LocalDateTime.now().minusMinutes(1))
                .bind("id", r.getId())
                .then().block();

        retraits.expirer().block();
        retraits.expirer().block();

        assertThat(bloque()).isZero();
    }

    @Test
    void onNePeutPasDepasserTroisBoitesEnPlusieursReservations() {
        enStock(10);
        reserver(client, 2).block();
        Boolean refusee = reserver(client, 2)
                .map(x -> false)
                .onErrorResume(e -> Mono.just(true))
                .block();

        assertThat(refusee).isTrue();
        assertThat(bloque()).isEqualTo(2);
    }

    @Autowired private com.yowyob.proxymedoc.application.service.DelivranceService delivrances;
    @Autowired private com.yowyob.proxymedoc.application.service.ControleVersion controle;

    private Utilisateur titulaire() {
        Utilisateur u = com.yowyob.proxymedoc.domain.model.Fixtures.pharmacien(0, officine.getId());
        u.setId(null);
        String unique = UUID.randomUUID().toString();
        u.setKernelSubject(unique);
        u.setEmail(unique + "@test.cm");
        Utilisateur cree = utilisateurs.save(u).block();
        db.sql("INSERT INTO habilitation (utilisateur_id, type, numero, pieces, statut, date_expiration, "
                        + "date_demande) VALUES (:u, 'PHARMACIEN_TITULAIRE', 'T-1', 'piece', 'VALIDEE', :fin, now())")
                .bind("u", cree.getId())
                .bind("fin", LocalDate.now().plusYears(1))
                .then().block();
        return cree;
    }

    private record Prete(Long id, Utilisateur pharmacien, String code) {
    }

    private Prete prete() {
        enStock(10);
        Utilisateur pharmacien = titulaire();
        Reservation r = reserver(client, 2).block();
        decisions.accepter(r.getId(), pharmacien, null).block();
        decisions.avancer(r.getId(), pharmacien, StatutReservation.EN_PREPARATION).block();
        decisions.avancer(r.getId(), pharmacien, StatutReservation.PRETE).block();
        return new Prete(r.getId(), pharmacien, decisions.code(r.getId(), client).block());
    }

    private Mono<String> delivrer(Prete p, String code, List<com.yowyob.proxymedoc.application.service
            .DelivranceService.Quantite> quantites) {
        return delivrances.delivrer(p.id(), p.pharmacien(),
                new com.yowyob.proxymedoc.application.service.DelivranceService.Demande(
                        0L, code, ModeReglement.ESPECES, null, quantites));
    }

    private int physique() {
        return db.sql("SELECT quantite_disponible FROM stock WHERE medicament_id = :m")
                .bind("m", produit.getId())
                .map(row -> row.get("quantite_disponible", Integer.class))
                .one().block();
    }

    private Throwable erreur(Mono<?> action) {
        return action.map(x -> (Throwable) new AssertionError("La délivrance aurait dû être refusée"))
                .onErrorResume(e -> Mono.just(e))
                .block();
    }

    @Test
    void uneDelivranceCompleteSortLeStockEtEmetLeRecu() {
        Prete p = prete();

        String numero = delivrer(p, p.code(), null).block();

        assertThat(numero).startsWith("REC-");
        assertThat(physique()).isEqualTo(8);
        assertThat(bloque()).isZero();
        assertThat(lectureRecus.duPatient(client.getId()).collectList().block())
                .singleElement()
                .satisfies(l -> assertThat(l.quantite()).isEqualTo(2));
    }

    @Test
    void uneDelivrancePartielleLibereLeReste() {
        Prete p = prete();

        delivrer(p, p.code(), List.of(new com.yowyob.proxymedoc.application.service.DelivranceService
                .Quantite(produit.getId(), 1))).block();

        assertThat(physique()).isEqualTo(9);
        assertThat(bloque()).isZero();
    }

    @Test
    void unMauvaisCodeEstRefuse() {
        Prete p = prete();

        assertThat(erreur(delivrer(p, "FAUX", null))).isInstanceOf(IllegalArgumentException.class);
        assertThat(physique()).isEqualTo(10);
        assertThat(bloque()).isEqualTo(2);
    }

    @Test
    void uneSecondeDelivranceEstRefusee() {
        Prete p = prete();
        delivrer(p, p.code(), null).block();

        assertThat(erreur(delivrer(p, p.code(), null)))
                .isInstanceOf(com.yowyob.proxymedoc.domain.exception.TransitionInterditeException.class);
        assertThat(physique()).isEqualTo(8);
    }

    @Test
    void uneDelivranceApresDeuxHeuresEstRefusee() {
        Prete p = prete();
        db.sql("UPDATE reservation SET expire_le = :passe WHERE id = :id")
                .bind("passe", LocalDateTime.now().minusMinutes(1))
                .bind("id", p.id())
                .then().block();

        assertThat(erreur(delivrer(p, p.code(), null)))
                .isInstanceOf(com.yowyob.proxymedoc.domain.exception.TransitionInterditeException.class);
        assertThat(physique()).isEqualTo(10);
    }

    @Test
    void uneVersionPerimeeAnnuleLaDelivrance() {
        Prete p = prete();

        Throwable e = erreur(controle.avec(p.id(), -5L, delivrer(p, p.code(), null)));

        assertThat(e).isInstanceOf(com.yowyob.proxymedoc.domain.exception.TransitionInterditeException.class);
        assertThat(physique()).isEqualTo(10);
        assertThat(bloque()).isEqualTo(2);
    }
}
