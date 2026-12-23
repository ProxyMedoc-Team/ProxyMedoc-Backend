package com.yowyob.proxymedoc.adapter.out.persistence;

import static com.yowyob.proxymedoc.domain.model.Fixtures.patient;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;
import com.yowyob.proxymedoc.application.port.out.AlerteDisponibiliteRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.BoiteReceptionPort;
import com.yowyob.proxymedoc.application.port.out.BoiteReceptionPort.Lecteur;
import com.yowyob.proxymedoc.application.port.out.EnvoiNotificationPort;
import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import com.yowyob.proxymedoc.application.port.out.EvenementsSortantsPort;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.model.AlerteDisponibilite;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.model.evenement.EvenementSortant;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.StockRevenu;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * Bloc 5 sur un vrai PostgreSQL : outbox annulée avec la transaction, réservation SKIP LOCKED,
 * dépôt local idempotent, déclenchement unique des alertes. Ignoré sans Docker.
 */
@EnabledIf("dockerDisponible")
@SpringBootTest(properties = {
        "app.security.kernel-jwks-uri=http://localhost:9/jwks.json",
        "app.dev-auth.enabled=false",
        "app.demo-data.enabled=false",
        // Le test distribue lui-même : pas de tâche planifiée concurrente.
        "app.evenements.distribution.enabled=false",
})
class NotificationsPostgresTest {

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

    @Autowired private EvenementsPort evenements;
    @Autowired private EvenementsSortantsPort outbox;
    @Autowired private EnvoiNotificationPort envoi;
    @Autowired private BoiteReceptionPort boite;
    @Autowired private AlerteDisponibiliteRepositoryPort alertes;
    @Autowired private UtilisateurRepositoryPort utilisateurs;
    @Autowired private TransactionalOperator transaction;
    @Autowired private DatabaseClient db;

    private Utilisateur client;
    private Utilisateur autre;

    @BeforeEach
    void donnees() {
        // Chaque test part d'une outbox vide (événements des tests précédents traités).
        db.sql("UPDATE evenement_sortant SET traite_le = now() WHERE traite_le IS NULL").then().block();
        client = compte();
        autre = compte();
    }

    private Utilisateur compte() {
        Utilisateur u = patient(0);
        u.setId(null);
        String unique = UUID.randomUUID().toString();
        u.setKernelSubject(unique);
        u.setEmail(unique + "@test.cm");
        return utilisateurs.save(u).block();
    }

    private long enAttente() {
        return db.sql("SELECT COUNT(*) AS n FROM evenement_sortant WHERE traite_le IS NULL")
                .map(row -> row.get("n", Long.class)).one().block();
    }

    // ------------------------------------------------------------------ NOT-01 : outbox

    @Test
    void unEvenementDUneTransactionAnnuleeNEstJamaisDistribue() {
        Mono<Void> action = evenements.publier(new StockRevenu(10L, 3L, 5L))
                .then(Mono.error(new IllegalStateException("action annulée")));
        try {
            action.as(transaction::transactional).block();
        } catch (IllegalStateException attendu) {
            // l'action échoue : sa transaction est annulée
        }
        assertThat(enAttente()).isZero();

        evenements.publier(new StockRevenu(10L, 3L, 5L)).as(transaction::transactional).block();
        assertThat(enAttente()).isEqualTo(1);
    }

    @Test
    void deuxDistributeursNePrennentJamaisLeMemeEvenement() {
        for (int i = 0; i < 20; i++) {
            evenements.publier(new StockRevenu(10L, (long) i, 5L)).block();
        }
        Mono<List<EvenementSortant>> un = Mono.defer(() -> outbox.reserver(15, Duration.ofMinutes(2)).collectList())
                .subscribeOn(Schedulers.parallel());
        Mono<List<EvenementSortant>> deux = Mono.defer(() -> outbox.reserver(15, Duration.ofMinutes(2)).collectList())
                .subscribeOn(Schedulers.parallel());
        var t = Mono.zip(un, deux).block();

        Set<Long> ids = new HashSet<>();
        t.getT1().forEach(e -> assertThat(ids.add(e.id())).isTrue());
        t.getT2().forEach(e -> assertThat(ids.add(e.id())).as("événement pris deux fois").isTrue());
        assertThat(ids).hasSize(20);
        // Bail en cours : un troisième passage ne reprend rien.
        assertThat(outbox.reserver(50, Duration.ofMinutes(2)).collectList().block()).isEmpty();
        // L'événement relu est complet.
        assertThat(t.getT1().getFirst().evenement()).isInstanceOf(StockRevenu.class);
    }

    @Test
    void unEvenementReporteRevientAuProchainEssai() {
        evenements.publier(new StockRevenu(10L, 1L, 5L)).block();
        EvenementSortant e = outbox.reserver(10, Duration.ofMinutes(2)).blockFirst();
        outbox.reporter(e.id(), LocalDateTime.now().minusSeconds(1), "panne").block();
        EvenementSortant repris = outbox.reserver(10, Duration.ofMinutes(2)).blockFirst();
        assertThat(repris.id()).isEqualTo(e.id());
        assertThat(repris.tentatives()).isEqualTo(1);
        outbox.marquerTraite(repris.id()).block();
        assertThat(enAttente()).isZero();
    }

    // ------------------------------------------------------------------ NOT-02 : boîte locale

    @Test
    void leDepotEstIdempotentEtLaBoiteEstPaginee() {
        envoi.envoyer(client, TypeNotification.RESERVATION, "Votre réservation n°1 est acceptée.", "evt-1-" + client.getId()).block();
        envoi.envoyer(client, TypeNotification.RESERVATION, "Votre réservation n°1 est acceptée.", "evt-1-" + client.getId()).block();
        envoi.envoyer(client, TypeNotification.COMPTE, "Autre", "evt-2-" + client.getId()).block();

        Lecteur lecteur = new Lecteur(client, null);
        var page = boite.page(lecteur, false, new Pagination(0, 1)).block();
        assertThat(page.total()).isEqualTo(2);
        assertThat(page.contenu()).hasSize(1);
        assertThat(boite.nombreNonLues(lecteur).block()).isEqualTo(2);

        String id = page.contenu().getFirst().id();
        assertThat(boite.marquerLue(new Lecteur(autre, null), id).block()).isFalse();
        assertThat(boite.marquerLue(lecteur, id).block()).isTrue();
        assertThat(boite.marquerLue(lecteur, id).block()).as("déjà lue : toujours un succès").isTrue();
        assertThat(boite.page(lecteur, true, new Pagination(0, 20)).block().total()).isEqualTo(1);
        assertThat(boite.marquerToutesLues(lecteur).block()).isEqualTo(1);
        assertThat(boite.nombreNonLues(lecteur).block()).isZero();
    }

    // ------------------------------------------------------------------ NOT-04 : alertes

    @Test
    void uneAlerteNeSeDeclenchequUneFoisMemeEnParallele() {
        LocalDateTime maintenant = LocalDateTime.now();
        AlerteDisponibilite a = alertes.save(AlerteDisponibilite.creer(client.getId(), "Amoxicilline", "500 mg",
                "Gélule", 3.8667, 11.5167, 5.0, maintenant)).block();

        Mono<Boolean> une = Mono.defer(() -> alertes.declencher(a.getId(), null, maintenant)).subscribeOn(Schedulers.parallel());
        Mono<Boolean> deux = Mono.defer(() -> alertes.declencher(a.getId(), null, maintenant)).subscribeOn(Schedulers.parallel());
        List<Boolean> resultats = Flux.merge(une, deux).collectList().block();

        assertThat(resultats).containsExactlyInAnyOrder(true, false);
        assertThat(alertes.enAttentePour(a.cle(), maintenant).collectList().block()).isEmpty();
    }

    @Test
    void unDoublonDAlerteEnAttenteEstRefuseParLaBase() {
        LocalDateTime maintenant = LocalDateTime.now();
        alertes.save(AlerteDisponibilite.creer(client.getId(), "Doliprane", "1 g", "Comprimé", 3.8667, 11.5167, 5.0,
                maintenant)).block();
        assertThat(alertes.existeEnAttente(client.getId(),
                AlerteDisponibilite.creer(client.getId(), "doliprane", "1G", "comprimé", 3.8667, 11.5167, 5.0, maintenant).cle(),
                maintenant).block()).isTrue();
        try {
            alertes.save(AlerteDisponibilite.creer(client.getId(), "DOLIPRANE", "1 g", "Comprimé", 3.9, 11.5, 2.0,
                    maintenant)).block();
            org.assertj.core.api.Assertions.fail("doublon accepté");
        } catch (RuntimeException attendu) {
            assertThat(attendu).hasMessageContaining("uq_alerte_en_attente");
        }
    }
}
