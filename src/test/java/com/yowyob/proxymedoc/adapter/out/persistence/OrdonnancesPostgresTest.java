package com.yowyob.proxymedoc.adapter.out.persistence;

import static com.yowyob.proxymedoc.domain.model.Fixtures.medecin;
import static com.yowyob.proxymedoc.domain.model.Fixtures.patient;
import static com.yowyob.proxymedoc.domain.model.Fixtures.pharmacie;
import static com.yowyob.proxymedoc.domain.model.Fixtures.pharmacien;
import static com.yowyob.proxymedoc.domain.model.Fixtures.produit;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;
import com.yowyob.proxymedoc.application.port.out.EngagementRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.OrdonnanceRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PartageRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PrescriptionRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.model.LignePrescription;
import com.yowyob.proxymedoc.domain.model.Ordonnance;
import com.yowyob.proxymedoc.domain.model.Partage;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Prescription;
import com.yowyob.proxymedoc.domain.model.ResultatVerification;
import com.yowyob.proxymedoc.domain.model.StatutPrescription;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * Bloc 3 sur un vrai PostgreSQL : migration, agrégats versionnés à identifiant UUID, invariants I2
 * (jamais plus que le prescrit, même avec deux officines simultanées) et I5 (un seul partage actif).
 */
@EnabledIf("dockerDisponible")
@SpringBootTest(properties = {
        "app.security.kernel-jwks-uri=http://localhost:9/jwks.json",
        "app.dev-auth.enabled=false",
        "app.demo-data.enabled=false",
})
class OrdonnancesPostgresTest {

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

    @Autowired private PrescriptionRepositoryPort prescriptions;
    @Autowired private PartageRepositoryPort partages;
    @Autowired private EngagementRepositoryPort engagements;
    @Autowired private UtilisateurRepositoryPort utilisateurs;
    @Autowired private PharmacieRepositoryPort pharmacies;
    @Autowired private OrdonnanceRepositoryPort ordonnances;
    @Autowired private DatabaseClient db;

    private Utilisateur docteur;
    private Utilisateur client;
    private Pharmacie officineA;
    private Pharmacie officineB;

    @BeforeEach
    void donnees() {
        docteur = utilisateur(medecin(0));
        client = utilisateur(patient(0));
        officineA = officine();
        officineB = officine();
    }

    private Utilisateur utilisateur(Utilisateur u) {
        String unique = UUID.randomUUID().toString();
        u.setId(null);
        u.setKernelSubject(unique);
        u.setEmail(unique + "@test.cm");
        return utilisateurs.save(u).block();
    }

    private Pharmacie officine() {
        Pharmacie p = pharmacie(0, StatutPharmacie.VALIDEE);
        p.setId(null);
        return pharmacies.save(p).block();
    }

    /** Ordonnance émise d'une ligne de {@code quantite} boîtes ; renvoie l'identifiant de la ligne. */
    private Long emiseAvecUneLigne(Prescription p, int quantite) {
        LignePrescription ligne = LignePrescription.creer(p.getId(), 1, produit(5, "Amoxicilline"), "1 cp", null,
                quantite, "boîte");
        prescriptions.save(p).block();
        List<LignePrescription> lignes = prescriptions.remplacerLignes(p.getId(), List.of(ligne)).collectList().block();
        Prescription relue = prescriptions.findById(p.getId()).block();
        relue.emettre(docteur, true, lignes, prescriptions.prochainNumero().block(), null, LocalDateTime.now());
        prescriptions.save(relue).block();
        return lignes.get(0).getId();
    }

    private LignePrescription ligne(UUID prescriptionId) {
        return prescriptions.findLignes(prescriptionId).blockFirst();
    }

    @Test
    void uneOrdonnanceSInsereSEmetEtSeVerrouilleParVersion() {
        Prescription p = Prescription.creer(docteur, client, LocalDateTime.now());
        emiseAvecUneLigne(p, 2);

        Prescription relue = prescriptions.findById(p.getId()).block();
        assertThat(relue.getCode()).startsWith("ORD-");
        assertThat(relue.getEmpreinte()).hasSize(64);
        assertThat(relue.getVersion()).isNotNull();

        Prescription perimee = prescriptions.findById(p.getId()).block();
        relue.setMotifAnnulation("modification concurrente");
        prescriptions.save(relue).block();
        assertThatThrownBy(() -> prescriptions.save(perimee).block()).isInstanceOf(OptimisticLockingFailureException.class);
    }

    @Test
    void lesNumerosDeCodeSontUniquesEtCroissants() {
        long premier = prescriptions.prochainNumero().block();
        assertThat(prescriptions.prochainNumero().block()).isGreaterThan(premier);
    }

    @Test
    void deuxOfficinesNeDepassentJamaisLaQuantitePrescrite() {
        Prescription p = Prescription.creer(docteur, client, LocalDateTime.now());
        Long ligneId = emiseAvecUneLigne(p, 3);

        Mono<Boolean> chezA = Mono.defer(() -> engagements.engager(ligneId, officineA.getId(), 2)).subscribeOn(Schedulers.parallel());
        Mono<Boolean> chezB = Mono.defer(() -> engagements.engager(ligneId, officineB.getId(), 2)).subscribeOn(Schedulers.parallel());
        var resultats = Mono.zip(chezA, chezB).block();

        assertThat(resultats.getT1() ^ resultats.getT2()).as("une seule des deux engage 2 sur 3").isTrue();
        LignePrescription l = ligne(p.getId());
        assertThat(l.engagee()).isEqualTo(2);
        assertThat(l.reliquat()).isEqualTo(1);
    }

    @Test
    void laDelivranceConsommeLEngagementDeLOfficine() {
        Prescription p = Prescription.creer(docteur, client, LocalDateTime.now());
        Long ligneId = emiseAvecUneLigne(p, 3);

        assertThat(engagements.engager(ligneId, officineA.getId(), 2).block()).isTrue();
        assertThat(engagements.aDesEngagements(p.getId(), officineA.getId()).block()).isTrue();
        assertThat(engagements.aDesEngagements(p.getId(), officineB.getId()).block()).isFalse();
        assertThat(engagements.delivrer(ligneId, officineB.getId(), 1).block()).as("rien d'engagé chez B").isFalse();

        assertThat(engagements.delivrer(ligneId, officineA.getId(), 1).block()).isTrue();
        assertThat(engagements.desengager(ligneId, officineA.getId(), 1).block()).isTrue();

        LignePrescription l = ligne(p.getId());
        assertThat(l.delivree()).isEqualTo(1);
        assertThat(l.engagee()).isZero();
        assertThat(l.reliquat()).isEqualTo(2);
        assertThat(engagements.aDesEngagements(p.getId(), officineA.getId()).block()).isFalse();
    }

    @Test
    void unSeulPartageActifParOrdonnance() {
        Prescription p = Prescription.creer(docteur, client, LocalDateTime.now());
        emiseAvecUneLigne(p, 1);
        Partage actif = partages.save(Partage.ouvrir(p.getId(), officineA.getId(), LocalDateTime.now())).block();

        assertThatThrownBy(() -> partages.save(Partage.ouvrir(p.getId(), officineB.getId(), LocalDateTime.now())).block())
                .isInstanceOf(DataIntegrityViolationException.class);

        actif.revoquer(LocalDateTime.now());
        partages.save(actif).block();
        partages.save(Partage.ouvrir(p.getId(), officineB.getId(), LocalDateTime.now())).block();
        assertThat(partages.findActif(p.getId()).block().getPharmacieId()).isEqualTo(officineB.getId());
    }

    @Test
    void lesPrixSontDesEntiersEnBase() {
        String type = db.sql("SELECT data_type FROM information_schema.columns "
                        + "WHERE table_name = 'stock' AND column_name = 'prix_unitaire'")
                .map(row -> row.get("data_type", String.class)).one().block();
        assertThat(type).isEqualTo("integer");
    }

    @Test
    void lEmpreinteDUneOrdonnancePapierPermetDeRepererUnDoublon() {
        String empreinte = UUID.randomUUID().toString().replace("-", "");
        assertThat(ordonnances.existsByEmpreinte(empreinte).block()).isFalse();
        ordonnances.save(Ordonnance.envoyer(client.getId(), officineA.getId(), "/x.pdf", empreinte, false)).block();
        assertThat(ordonnances.existsByEmpreinte(empreinte).block()).isTrue();
    }

    // ------------------------------------------------------------------ bloc 3 P2

    @Test
    void laCorrectionChaineLesDeuxVersionsEnBase() {
        Prescription ancienne = Prescription.creer(docteur, client, LocalDateTime.now());
        emiseAvecUneLigne(ancienne, 2);
        Prescription relue = prescriptions.findById(ancienne.getId()).block();
        List<LignePrescription> lignes = prescriptions.findLignes(ancienne.getId()).collectList().block();

        Prescription nouvelle = relue.remplacer(docteur, lignes, LocalDateTime.now());
        prescriptions.save(nouvelle).block();
        prescriptions.remplacerLignes(nouvelle.getId(), lignes.stream().map(l -> l.copierPour(nouvelle.getId())).toList())
                .collectList().block();
        prescriptions.save(relue).block();

        Prescription remplacee = prescriptions.findById(ancienne.getId()).block();
        assertThat(remplacee.getStatut()).isEqualTo(StatutPrescription.REMPLACEE);
        assertThat(remplacee.getRemplaceeParId()).isEqualTo(nouvelle.getId());
        assertThat(prescriptions.findById(nouvelle.getId()).block().getRemplaceId()).isEqualTo(ancienne.getId());
        assertThat(ligne(nouvelle.getId()).prescrite()).isEqualTo(2);
        // Une version ne peut être corrigée qu'une fois : remplace_id est unique.
        Prescription doublon = Prescription.creer(docteur, client, LocalDateTime.now());
        doublon.setRemplaceId(ancienne.getId());
        assertThatThrownBy(() -> prescriptions.save(doublon).block()).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void uneOrdonnanceNumeriseeSEnregistreSansMedecinEtSeSertCommeLesAutres() {
        Utilisateur titulaire = utilisateur(pharmacien(0, officineA.getId()));
        Ordonnance papier = ordonnances.save(Ordonnance.envoyer(client.getId(), officineA.getId(), "/x.pdf", "e", false)).block();
        papier.verifier(titulaire, ResultatVerification.CONFORME, null, LocalDateTime.now());
        ordonnances.save(papier).block();

        Prescription p = Prescription.transcrire(papier, titulaire, prescriptions.prochainNumero().block(), LocalDateTime.now());
        prescriptions.save(p).block();
        LignePrescription l = LignePrescription.creer(p.getId(), 1, produit(5, "Amoxicilline"), "1 cp", null, 2, "boîte");
        Long ligneId = prescriptions.remplacerLignes(p.getId(), List.of(l)).blockFirst().getId();

        Prescription relue = prescriptions.findByOrdonnancePapierId(papier.getId()).block();
        assertThat(relue.getId()).isEqualTo(p.getId());
        assertThat(relue.getMedecinId()).isNull();
        assertThat(relue.estNumerisee()).isTrue();
        assertThat(prescriptions.findByOrdonnancePapierIds(List.of(papier.getId())).collectList().block()).hasSize(1);
        assertThat(engagements.engager(ligneId, officineA.getId(), 2).block()).isTrue();
        assertThat(engagements.engager(ligneId, officineA.getId(), 1).block()).isFalse();

        // Une ordonnance papier n'est transcrite qu'une fois.
        Prescription seconde = Prescription.transcrire(papier, titulaire, prescriptions.prochainNumero().block(),
                LocalDateTime.now());
        assertThatThrownBy(() -> prescriptions.save(seconde).block()).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void uneOrdonnanceElectroniqueSansMedecinEstRejeteeParLaBase() {
        Prescription p = Prescription.creer(docteur, client, LocalDateTime.now());
        p.setMedecinId(null);
        assertThatThrownBy(() -> prescriptions.save(p).block()).isInstanceOf(DataIntegrityViolationException.class);
    }
}
