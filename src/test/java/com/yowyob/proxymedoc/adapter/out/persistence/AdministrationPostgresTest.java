package com.yowyob.proxymedoc.adapter.out.persistence;

import static com.yowyob.proxymedoc.domain.model.Fixtures.admin;
import static com.yowyob.proxymedoc.domain.model.Fixtures.patient;
import static com.yowyob.proxymedoc.domain.model.Fixtures.pharmacie;
import static com.yowyob.proxymedoc.domain.model.Fixtures.pharmacien;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;
import com.yowyob.proxymedoc.application.port.in.ConformiteUseCase;
import com.yowyob.proxymedoc.application.port.in.SignalementsUseCase;
import com.yowyob.proxymedoc.application.port.in.SignalementsUseCase.DemandeSignalement;
import com.yowyob.proxymedoc.application.port.in.StatistiquesUseCase;
import com.yowyob.proxymedoc.application.port.out.AnonymisationPort;
import com.yowyob.proxymedoc.application.port.out.DemandeEffacementRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.SignalementRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.model.DemandeEffacement;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Signalement;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.Utilisateur;

/**
 * Bloc 7 sur un vrai PostgreSQL : effacement accepté (anonymisation complète en une transaction,
 * données conservées), unicité de la demande en attente, traitement unique d'un signalement,
 * requêtes du tableau de bord. Ignoré sans Docker.
 */
@EnabledIf("dockerDisponible")
@SpringBootTest(properties = {
        "app.security.kernel-jwks-uri=http://localhost:9/jwks.json",
        "app.dev-auth.enabled=false",
        "app.demo-data.enabled=false",
        "app.evenements.distribution.enabled=false",
})
class AdministrationPostgresTest {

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

    @Autowired private ConformiteUseCase conformite;
    @Autowired private SignalementsUseCase signalementsService;
    @Autowired private StatistiquesUseCase statistiques;
    @Autowired private SignalementRepositoryPort signalements;
    @Autowired private DemandeEffacementRepositoryPort demandes;
    @Autowired private UtilisateurRepositoryPort utilisateurs;
    @Autowired private PharmacieRepositoryPort pharmacies;
    @Autowired private DatabaseClient db;

    private Utilisateur client;
    private Utilisateur administrateur;
    private Pharmacie officine;

    @BeforeEach
    void donnees() {
        client = compte(patient(0));
        administrateur = compte(admin(0));
        Pharmacie p = pharmacie(0, StatutPharmacie.VALIDEE);
        p.setId(null);
        officine = pharmacies.save(p).block();
    }

    private Utilisateur compte(Utilisateur u) {
        u.setId(null);
        String unique = UUID.randomUUID().toString();
        u.setKernelSubject(unique);
        u.setEmail(unique + "@test.cm");
        return utilisateurs.save(u).block();
    }

    private long compter(String sql) {
        return db.sql(sql).bind("id", client.getId()).map(row -> row.get(0, Long.class)).one().block();
    }

    private void inserer(String sql) {
        db.sql(sql).bind("id", client.getId()).bind("pharmacie", officine.getId()).then().block();
    }

    @Test
    void unEffacementAccepteAnonymiseLeCompteEtGardeCeQuiDoitLEtre() {
        Utilisateur moi = utilisateurs.findById(client.getId()).block();
        moi.setTelephone("+237 699 00 00 00");
        utilisateurs.save(moi).block();
        inserer("INSERT INTO ordonnance (patient_id, pharmacie_id, date_envoi, statut) VALUES (:id, :pharmacie, now(), 'EN_ATTENTE')");
        inserer("INSERT INTO notification (destinataire_id, type, message, date_envoi) "
                + "SELECT :id, 'COMPTE', 'Bienvenue', now() FROM pharmacie WHERE id = :pharmacie");
        inserer("INSERT INTO recherche (terme, date_recherche, utilisateur_id) "
                + "SELECT 'paracetamol', now(), :id FROM pharmacie WHERE id = :pharmacie");
        inserer("INSERT INTO alerte_disponibilite (patient_id, denomination, libelle, latitude, longitude, rayon_km, "
                + "cree_le, expire_le) SELECT :id, 'paracetamol', 'Paracétamol', 3.8, 11.5, 5, now(), now() + interval '30 days' "
                + "FROM pharmacie WHERE id = :pharmacie");
        Signalement s = signalementsService.signaler(client,
                new DemandeSignalement(officine.getId(), "PRIX", null, "Mon voisin dit que le prix est faux")).block();

        DemandeEffacement d = conformite.demanderEffacement(client, "Je quitte ProxyMédoc").block();
        conformite.decider(administrateur, d.getId(), "ACCEPTER", "Aucune délivrance en cours").block();

        Utilisateur apres = utilisateurs.findById(client.getId()).block();
        assertThat(apres.estAnonymise()).isTrue();
        assertThat(apres.getNom()).isEqualTo(Utilisateur.NOM_ANONYME);
        assertThat(apres.getTelephone()).isNull();
        assertThat(apres.getEmail()).endsWith("@anonyme.invalid");
        assertThat(apres.getKernelSubject()).isEqualTo(client.getKernelSubject());
        // Effacé.
        assertThat(compter("SELECT COUNT(*) FROM alerte_disponibilite WHERE patient_id = :id")).isZero();
        assertThat(compter("SELECT COUNT(*) FROM notification WHERE destinataire_id = :id")).isZero();
        assertThat(compter("SELECT COUNT(*) FROM recherche WHERE utilisateur_id = :id")).isZero();
        assertThat(signalements.findById(s.getId()).block().getMessage()).isEqualTo(AnonymisationPort.TEXTE_EFFACE);
        // Conservé : l'ordonnance reste rattachée au compte anonymisé.
        assertThat(compter("SELECT COUNT(*) FROM ordonnance WHERE patient_id = :id")).isEqualTo(1);
        assertThat(demandes.findById(d.getId()).block().getStatut()).isEqualTo(DemandeEffacement.Statut.ACCEPTEE);
    }

    @Test
    void laBaseRefuseDeuxDemandesEnAttentePourLeMemePatient() {
        demandes.save(DemandeEffacement.demander(client, null, LocalDateTime.now())).block();
        assertThatThrownBy(() -> demandes.save(DemandeEffacement.demander(client, null, LocalDateTime.now())).block())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void unSignalementNEstTraiteQuUneFois() {
        Signalement s = signalementsService.signaler(client,
                new DemandeSignalement(officine.getId(), "HORAIRES", null, "Fermé à 18 h")).block();
        Utilisateur membre = compte(pharmacien(0, officine.getId()));

        Signalement premier = signalements.findById(s.getId()).block();
        Signalement second = signalements.findById(s.getId()).block();
        premier.traiter(membre, "Horaires corrigés", LocalDateTime.now());
        second.traiter(membre, "Autre réponse", LocalDateTime.now());

        assertThat(signalements.traiter(premier).block()).isTrue();
        assertThat(signalements.traiter(second).block()).isFalse();
        Signalement relu = signalements.findById(s.getId()).block();
        assertThat(relu.getStatut()).isEqualTo(Signalement.Statut.TRAITE);
        assertThat(relu.getReponse()).isEqualTo("Horaires corrigés");
    }

    @Test
    void leTableauDeBordSExecuteEtMasqueLesPetitsChiffres() {
        Map<String, Object> stats = statistiques.statistiques().block();
        assertThat(stats).containsKeys("patients", "pharmacies", "ordonnances", "ordonnancesPapier", "reservations",
                "plusRecherches30j", "masques", "seuilAnonymat");
        @SuppressWarnings("unchecked")
        List<String> masques = (List<String>) stats.get("masques");
        masques.forEach(cle -> assertThat(cle).isNotBlank());
        Object patients = stats.get("patients");
        assertThat(patients == null || ((Number) patients).longValue() == 0 || ((Number) patients).longValue() >= 5).isTrue();
    }
}
