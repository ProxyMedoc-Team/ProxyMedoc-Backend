package com.yowyob.proxymedoc.adapter.out.persistence;

import static com.yowyob.proxymedoc.domain.model.Fixtures.medicament;
import static com.yowyob.proxymedoc.domain.model.Fixtures.patient;
import static com.yowyob.proxymedoc.domain.model.Fixtures.pharmacie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.OrdonnanceRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.ReservationRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.Ordonnance;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Reservation;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.Stock;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * Persistance sur un vrai PostgreSQL (même image qu'en production) : schéma Liquibase, insertions
 * des agrégats versionnés, blocage atomique du stock et verrous optimistes. Ignoré sans Docker.
 */
@EnabledIf("dockerDisponible")
@SpringBootTest(properties = {
        "app.security.kernel-jwks-uri=http://localhost:9/jwks.json",
        "app.dev-auth.enabled=false",
        "app.demo-data.enabled=false",
})
class PersistancePostgresTest {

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
    @Autowired private ReservationRepositoryPort reservations;
    @Autowired private OrdonnanceRepositoryPort ordonnances;
    @Autowired private com.yowyob.proxymedoc.application.port.out.MembreOfficineRepositoryPort membres;

    private Pharmacie officine;
    private Utilisateur client;
    private Medicament amoxicilline;

    @BeforeEach
    void donnees() {
        Pharmacie p = pharmacie(0, StatutPharmacie.VALIDEE);
        p.setId(null);
        officine = pharmacies.save(p).block();

        Utilisateur u = patient(0);
        u.setId(null);
        String unique = UUID.randomUUID().toString();
        u.setKernelSubject(unique);
        u.setEmail(unique + "@test.cm");
        client = utilisateurs.save(u).block();

        Medicament m = medicament(0, officine.getId(), "Amoxicilline", "500 mg");
        m.setId(null);
        amoxicilline = medicaments.save(m).block();
    }

    /** Bloc 2 : les quantités ne s'écrivent jamais par save, seulement par un mouvement. */
    private Stock stockDe(int quantite) {
        Stock s = stocks.save(Stock.nouveau(amoxicilline.getId(), officine.getId())).block();
        stocks.appliquerMouvement(s.getId(), quantite, null).block();
        return relire();
    }

    private Stock relire() {
        return stocks.findByMedicamentIdAndPharmacieId(amoxicilline.getId(), officine.getId()).block();
    }

    /** REC-03 : requête ciblée (dénomination normalisée en base) et unité de vente enregistrée. */
    @Test
    void couvertureNeLitQueLesOffresDesDenominationsDemandees() {
        Stock stock = stockDe(4);
        stock.definirUniteVente("boîte");
        stocks.save(stock).block();
        assertThat(relire().getUniteVente()).isEqualTo("boîte");

        assertThat(stocks.findReservablesValideesParDenominations(java.util.List.of("amoxicilline")).map(Stock::getId)
                .collectList().block()).contains(stock.getId());
        assertThat(stocks.findReservablesValideesParDenominations(java.util.List.of("paracetamol")).map(Stock::getId)
                .collectList().block()).doesNotContain(stock.getId());
    }

    @Test
    void lesAgregatsVersionnesSInserentPuisSeMettentAJour() {
        assertThat(officine.getId()).isNotNull();

        Stock stock = stockDe(4);
        assertThat(stock.getId()).isNotNull();
        stock.modifierOffre(500L, null, null, null);
        assertThat(stocks.save(stock).block().getPrixUnitaire()).isEqualTo(500);
        assertThat(stocks.appliquerMouvement(stock.getId(), null, 6).block().physiqueApres()).isEqualTo(6);
        assertThat(relire().quantite()).isEqualTo(6);

        Reservation r = reservations.save(Reservation.creer(client.getId(), amoxicilline, officine.getId(), 6, 2, null))
                .block();
        assertThat(r.getId()).isNotNull();

        Ordonnance o = ordonnances.save(Ordonnance.envoyer(client.getId(), officine.getId(), "/x.pdf")).block();
        assertThat(o.getId()).isNotNull();
    }

    @Test
    void deuxReservationsSimultaneesNePrennentPasLaMemeDerniereBoite() {
        stockDe(1);
        Mono<Boolean> une = Mono.defer(() -> stocks.bloquer(amoxicilline.getId(), officine.getId(), 1))
                .subscribeOn(Schedulers.parallel());
        Mono<Boolean> autre = Mono.defer(() -> stocks.bloquer(amoxicilline.getId(), officine.getId(), 1))
                .subscribeOn(Schedulers.parallel());

        var resultats = Mono.zip(une, autre).block();

        assertThat(resultats.getT1() ^ resultats.getT2()).as("une seule réservation obtient la boîte").isTrue();
        assertThat(relire().disponible()).isZero();
    }

    @Test
    void unBlocageConcurrentNEstPasEcraseParUneMiseAJourDuPharmacien() {
        stockDe(5);
        Stock luParLePharmacien = relire();

        assertThat(stocks.bloquer(amoxicilline.getId(), officine.getId(), 2).block()).isTrue();

        luParLePharmacien.modifierOffre(900L, null, null, null);
        assertThatThrownBy(() -> stocks.save(luParLePharmacien).block())
                .isInstanceOf(OptimisticLockingFailureException.class);
        assertThat(relire().quantiteBloquee()).isEqualTo(2);
    }

    @Test
    void leRetraitSortLesUnitesDuStockEtLaLiberationLesRend() {
        stockDe(5);
        stocks.bloquer(amoxicilline.getId(), officine.getId(), 3).block();

        assertThat(stocks.consommer(amoxicilline.getId(), officine.getId(), 2).block()).isTrue();
        Stock apresRetrait = relire();
        assertThat(apresRetrait.quantite()).isEqualTo(3);
        assertThat(apresRetrait.quantiteBloquee()).isEqualTo(1);

        stocks.liberer(amoxicilline.getId(), officine.getId(), 1).block();
        assertThat(relire().disponible()).isEqualTo(3);
        assertThat(stocks.consommer(amoxicilline.getId(), officine.getId(), 1).block()).isFalse();
    }

    @Test
    void unSaveDeLOffreNEcraseNiLePhysiqueNiLeBloque() {
        Stock stock = stockDe(5);
        stock.setQuantiteDisponible(99);
        stock.setQuantiteBloquee(42);
        stock.modifierOffre(700L, null, null, null);
        stocks.save(stock).block();
        Stock relu = relire();
        assertThat(relu.getPrixUnitaire()).isEqualTo(700);
        assertThat(relu.quantite()).isEqualTo(5);
        assertThat(relu.quantiteBloquee()).isZero();
    }

    @Test
    void unInventaireNePeutPasDescendreSousLeStockReserve() {
        Stock stock = stockDe(5);
        assertThat(stocks.bloquer(amoxicilline.getId(), officine.getId(), 3).block()).isTrue();

        assertThat(stocks.appliquerMouvement(stock.getId(), null, 2).blockOptional()).isEmpty();
        assertThat(stocks.appliquerMouvement(stock.getId(), -3, null).blockOptional()).isEmpty();
        assertThat(relire().quantite()).isEqualTo(5);

        assertThat(stocks.appliquerMouvement(stock.getId(), null, 3).block().physiqueApres()).isEqualTo(3);
        assertThat(relire().disponible()).isZero();
    }

    @Test
    void uneOffreDesactiveeOuNonDelivrableNePeutPasEtreBloquee() {
        Stock stock = stockDe(5);
        stock.modifierOffre(null, null, false, null);
        stocks.save(stock).block();
        assertThat(stocks.bloquer(amoxicilline.getId(), officine.getId(), 1).block()).isFalse();

        Stock relu = relire();
        relu.modifierOffre(null, null, true, null);
        relu.desactiver();
        stocks.save(relu).block();
        assertThat(stocks.bloquer(amoxicilline.getId(), officine.getId(), 1).block()).isFalse();
        assertThat(relire().quantiteBloquee()).isZero();
    }

    /** IDN-06 : invitation, acceptation conditionnelle (une seule réponse gagne), unicité, retrait. */
    @Test
    void lePersonnelDOfficineSePersisteEtNAcceptQuUneReponse() {
        var maintenant = java.time.LocalDateTime.now();
        var m = membres.save(com.yowyob.proxymedoc.domain.model.MembreOfficine.inviter(officine.getId(), client.getEmail(),
                null, null, maintenant)).block();
        assertThat(m.getId()).isNotNull();
        assertThat(membres.invitationsPour(client.getId(), client.getEmail()).collectList().block()).hasSize(1);
        // Une seconde invitation en cours pour le même email : refusée par l'index unique.
        assertThatThrownBy(() -> membres.save(com.yowyob.proxymedoc.domain.model.MembreOfficine.inviter(officine.getId(),
                client.getEmail(), null, null, maintenant)).block())
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);

        var INVITE = com.yowyob.proxymedoc.domain.model.StatutMembre.INVITE;
        var ACTIF = com.yowyob.proxymedoc.domain.model.StatutMembre.ACTIF;
        var REFUSE = com.yowyob.proxymedoc.domain.model.StatutMembre.REFUSE;
        var RETIRE = com.yowyob.proxymedoc.domain.model.StatutMembre.RETIRE;
        assertThat(membres.changerStatut(m.getId(), INVITE, ACTIF, client.getId(), null, maintenant).block()).isTrue();
        assertThat(membres.changerStatut(m.getId(), INVITE, REFUSE, client.getId(), null, maintenant).block()).isFalse();
        var actif = membres.actif(client.getId(), officine.getId()).block();
        assertThat(actif.getStatut()).isEqualTo(ACTIF);
        assertThat(actif.getUtilisateurId()).isEqualTo(client.getId());
        assertThat(actif.getDateReponse()).isNotNull();
        assertThat(membres.utilisateursActifs(officine.getId()).collectList().block()).containsExactly(client.getId());

        assertThat(membres.changerStatut(m.getId(), ACTIF, RETIRE, null, client.getId(), maintenant).block()).isTrue();
        var retire = membres.findById(m.getId()).block();
        assertThat(retire.getStatut()).isEqualTo(RETIRE);
        assertThat(retire.getRetirePar()).isEqualTo(client.getId());
        assertThat(retire.getDateRetrait()).isNotNull();
        assertThat(retire.getUtilisateurId()).isEqualTo(client.getId());
        assertThat(membres.actif(client.getId(), officine.getId()).block()).isNull();
    }

    /** IDN-08 : une vue en contexte s'enregistre avec le rôle et l'officine du compte, jamais ceux du contexte. */
    @Test
    void uneVueEnContexteNEcrasePasLeRoleDuCompte() {
        Utilisateur vue = client.enContexte(com.yowyob.proxymedoc.domain.model.Role.PHARMACIE, officine.getId(),
                com.yowyob.proxymedoc.domain.model.RoleOfficine.PREPARATEUR);
        vue.setContexteActif("OFFICINE:" + officine.getId());
        utilisateurs.save(vue).block();
        Utilisateur relu = utilisateurs.findById(client.getId()).block();
        assertThat(relu.getRole()).isEqualTo(com.yowyob.proxymedoc.domain.model.Role.PATIENT);
        assertThat(relu.getPharmacieId()).isNull();
        assertThat(relu.getContexteActif()).isEqualTo("OFFICINE:" + officine.getId());
    }
}
