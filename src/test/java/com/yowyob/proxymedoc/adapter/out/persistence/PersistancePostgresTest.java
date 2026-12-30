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
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;
import com.yowyob.proxymedoc.application.context.CorrelationId;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.JournalAuditPort;
import com.yowyob.proxymedoc.application.port.out.OrdonnanceRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.ReservationRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.EvenementAudit;
import com.yowyob.proxymedoc.domain.model.EvenementAuditEnregistre;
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
    @Autowired private JournalAuditPort journalAudit;
    @Autowired private DatabaseClient db;
    @Autowired private TransactionalOperator transactions;
    @Autowired private com.yowyob.proxymedoc.application.port.out.JournalAuditLecturePort lectureAudit;
    @Autowired private com.yowyob.proxymedoc.application.port.out.IdempotencePort idempotence;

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

    @Test
    void leJournalPersisteUneListeBlancheEtUneEmpreinteVerifiable() {
        UUID id = UUID.randomUUID();
        String correlation = UUID.randomUUID().toString();
        EvenementAuditEnregistre ajoute = journalAudit.enregistrer(evenement(id, null))
                .contextWrite(context -> context.put(CorrelationId.CONTEXT_KEY, correlation))
                .block();

        assertThat(ajoute.evenement().correlationId()).isEqualTo(correlation);
        assertThat(ajoute.empreintePrecedente()).hasSize(64);
        assertThat(ajoute.empreinte()).isEqualTo(
                com.yowyob.proxymedoc.domain.model.EmpreinteAudit.calculer(
                        ajoute.evenement(), ajoute.empreintePrecedente()));

        String colonnes = db.sql("""
                SELECT string_agg(column_name, ',' ORDER BY ordinal_position) AS colonnes
                  FROM information_schema.columns
                 WHERE table_schema = current_schema() AND table_name = 'journal_audit'
                """)
                .map((row, metadata) -> row.get("colonnes", String.class))
                .one().block();
        assertThat(colonnes).isEqualTo("id,rang,acteur_id,role,contexte_type,contexte_id,objet_type,objet_id,action,"
                + "ancien_statut,nouveau_statut,date_utc,correlation_id,ip,application,empreinte_precedente,empreinte");

        String persiste = db.sql("SELECT empreinte FROM journal_audit WHERE id = :id")
                .bind("id", id)
                .map((row, metadata) -> row.get("empreinte", String.class))
                .one().block();
        assertThat(persiste).isEqualTo(ajoute.empreinte());
    }

    @Test
    void auditEtModificationMetierSontAnnulesAvecLaTransactionAppelante() {
        UUID id = UUID.randomUUID();
        String avant = lireTeteAudit();
        String nomAvant = lireNomPharmacie();
        EvenementAudit audit = new EvenementAudit(id, client.getId().toString(), "PATIENT", null, null,
                "PHARMACIE", officine.getId().toString(), "PHARMACIE_MODIFIEE", null, null,
                java.time.Instant.now(), UUID.randomUUID().toString());
        Mono<Void> actionAnnulee = db.sql("UPDATE pharmacie SET nom = :nom WHERE id = :id")
                .bind("nom", nomAvant + "-rollback")
                .bind("id", officine.getId())
                .then()
                .then(journalAudit.enregistrer(audit).then())
                .then(Mono.error(new IllegalStateException("rollback de test")));

        transactions.transactional(actionAnnulee)
                .onErrorResume(IllegalStateException.class, erreur -> Mono.empty())
                .block();

        assertThat(compteAudit(id)).isZero();
        assertThat(lireTeteAudit()).isEqualTo(avant);
        assertThat(lireNomPharmacie()).isEqualTo(nomAvant);
    }

    @Test
    void uneErreurDuJournalAnnuleLaModificationMetier() {
        UUID id = UUID.randomUUID();
        String avant = lireTeteAudit();
        String nomAvant = lireNomPharmacie();
        EvenementAudit audit = new EvenementAudit(id, client.getId().toString(), "PATIENT", null, null,
                "PHARMACIE", officine.getId().toString(), "PHARMACIE_MODIFIEE", null, null,
                java.time.Instant.now(), UUID.randomUUID().toString());
        Mono<Void> actionRefusee = db.sql("UPDATE pharmacie SET nom = :nom WHERE id = :id")
                .bind("nom", nomAvant + "-audit-failure")
                .bind("id", officine.getId())
                .then()
                .then(db.sql("DELETE FROM journal_audit_chaine WHERE singleton = TRUE").then())
                .then(journalAudit.enregistrer(audit).then());

        transactions.transactional(actionRefusee)
                .onErrorResume(erreur -> {
                    assertThat(erreur).isInstanceOf(IllegalStateException.class)
                            .hasMessageContaining("tête de la chaîne d'audit est absente");
                    return Mono.empty();
                })
                .block();

        assertThat(compteAudit(id)).isZero();
        assertThat(lireTeteAudit()).isEqualTo(avant);
        assertThat(lireNomPharmacie()).isEqualTo(nomAvant);
    }

    @Test
    void leJournalRefuseLaSuppressionSql() {
        UUID id = UUID.randomUUID();
        journalAudit.enregistrer(evenement(id, UUID.randomUUID().toString())).block();

        assertThatThrownBy(() -> db.sql("DELETE FROM journal_audit WHERE id = :id")
                .bind("id", id).then().block()).isInstanceOf(RuntimeException.class);
        assertThat(compteAudit(id)).isEqualTo(1);
    }

    // ------------------------------------------------------------------ bloc 6 : AUD-01 à AUD-04

    @Test
    void laDateEtLeContexteRelusRedonnentLEmpreinteEnregistree() {
        UUID id = UUID.randomUUID();
        // Nanosecondes non nulles : PostgreSQL n'en garde que les microsecondes.
        java.time.Instant date = java.time.Instant.parse("2026-12-30T10:15:30.123456789Z");
        EvenementAudit evenement = new EvenementAudit(id, "42", "PHARMACIE", "OFFICINE", officine.getId().toString(),
                "RESERVATION", "7", "RESERVATION_STATUT_MODIFIE", "EN_ATTENTE", "VALIDEE", date, null);
        EvenementAuditEnregistre ajoute = journalAudit.enregistrer(evenement)
                .contextWrite(c -> c.put(com.yowyob.proxymedoc.application.context.ContexteRequete.IP_KEY, "203.0.113.7")
                        .put(com.yowyob.proxymedoc.application.context.ContexteRequete.APPLICATION_KEY, "proxymedoc-web"))
                .block();

        var relue = lectureAudit.chaine().filter(e -> e.evenement().id().equals(id)).blockFirst();
        assertThat(relue.evenement().dateUtc()).isEqualTo(java.time.Instant.parse("2026-12-30T10:15:30.123456Z"));
        assertThat(relue.evenement().ip()).isEqualTo("203.0.113.7");
        assertThat(relue.evenement().application()).isEqualTo("proxymedoc-web");
        assertThat(relue.empreinte()).isEqualTo(ajoute.empreinte());
        assertThat(com.yowyob.proxymedoc.domain.model.EmpreinteAudit.calculer(relue.evenement(), relue.empreintePrecedente()))
                .isEqualTo(relue.empreinte());
    }

    @Test
    void laChaineEntiereSeVerifieEtUneAlterationEstDetectee() {
        journalAudit.enregistrer(evenement(UUID.randomUUID(), null)).block();
        UUID cible = UUID.randomUUID();
        journalAudit.enregistrer(evenement(cible, null)).block();
        journalAudit.enregistrer(evenement(UUID.randomUUID(), null)).block();

        var saine = lectureAudit.chaine()
                .reduce(com.yowyob.proxymedoc.domain.model.VerificationAudit.depart(),
                        com.yowyob.proxymedoc.domain.model.VerificationAudit::suivante)
                .zipWith(lectureAudit.tete(), com.yowyob.proxymedoc.domain.model.VerificationAudit::avecTete)
                .block();
        assertThat(saine.valide()).isTrue();
        assertThat(saine.lignesVerifiees()).isGreaterThanOrEqualTo(3);

        // Altération faite en contournant la protection (propriétaire de la table), puis annulée.
        var alteree = new java.util.concurrent.atomic.AtomicReference<com.yowyob.proxymedoc.domain.model.VerificationAudit>();
        transactions.transactional(db.sql("ALTER TABLE journal_audit DISABLE TRIGGER journal_audit_sans_update_delete").then()
                        .then(db.sql("UPDATE journal_audit SET nouveau_statut = 'ANNULEE' WHERE id = :id").bind("id", cible).then())
                        .then(lectureAudit.chaine()
                                .reduce(com.yowyob.proxymedoc.domain.model.VerificationAudit.depart(),
                                        com.yowyob.proxymedoc.domain.model.VerificationAudit::suivante))
                        .doOnNext(alteree::set)
                        .then(Mono.error(new IllegalStateException("annulation"))))
                .onErrorResume(IllegalStateException.class, e -> Mono.empty())
                .block();
        assertThat(alteree.get().valide()).isFalse();
        assertThat(alteree.get().premiereRupture().raison()).isEqualTo("EMPREINTE_INVALIDE");
    }

    @Test
    void laRechercheFiltreParActeurObjetEtOfficine() {
        UUID objet = UUID.randomUUID();
        String officineId = officine.getId().toString();
        journalAudit.enregistrer(new EvenementAudit(UUID.randomUUID(), "9001", "PATIENT", "OFFICINE", officineId,
                "PRESCRIPTION", objet.toString(), "PRESCRIPTION_PARTAGEE", "NON_PARTAGEE", "PARTAGEE",
                java.time.Instant.now(), null)).block();
        journalAudit.enregistrer(new EvenementAudit(UUID.randomUUID(), "9002", "PATIENT", null, null,
                "PRESCRIPTION", objet.toString(), "PRESCRIPTION_PARTAGE_REVOQUE", "PARTAGEE", "NON_PARTAGEE",
                java.time.Instant.now(), null)).block();

        var parActeur = lectureAudit.rechercher(new com.yowyob.proxymedoc.domain.model.FiltreAudit("9001", null, null,
                null, null, null, null), com.yowyob.proxymedoc.domain.model.Pagination.de(0, 10)).block();
        assertThat(parActeur.total()).isEqualTo(1);
        assertThat(parActeur.contenu().getFirst().evenement().action()).isEqualTo("PRESCRIPTION_PARTAGEE");

        var parObjet = lectureAudit.rechercher(new com.yowyob.proxymedoc.domain.model.FiltreAudit(null, "PRESCRIPTION",
                objet.toString(), null, null, null, null), com.yowyob.proxymedoc.domain.model.Pagination.de(0, 10)).block();
        assertThat(parObjet.total()).isEqualTo(2);
        // Les plus récents d'abord, sauf ?tri=date.
        assertThat(parObjet.contenu().getFirst().evenement().acteurId()).isEqualTo("9002");
        var anciens = lectureAudit.rechercher(new com.yowyob.proxymedoc.domain.model.FiltreAudit(null, "PRESCRIPTION",
                objet.toString(), null, null, null, null), com.yowyob.proxymedoc.domain.model.Pagination.de(0, 10,
                com.yowyob.proxymedoc.domain.model.Tri.croissant("date"))).block();
        assertThat(anciens.contenu().getFirst().evenement().acteurId()).isEqualTo("9001");

        var deLOfficine = lectureAudit.rechercher(new com.yowyob.proxymedoc.domain.model.FiltreAudit(null, "PRESCRIPTION",
                objet.toString(), "OFFICINE", officineId, null, null), com.yowyob.proxymedoc.domain.model.Pagination.de(0, 10)).block();
        assertThat(deLOfficine.total()).isEqualTo(1);
    }

    @Test
    void uneCleIdempotenceSeReserveUneFoisPuisRejoueLaReponse() {
        long utilisateur = 777L;
        String cle = "cle-" + UUID.randomUUID();
        assertThat(idempotence.reserver(utilisateur, cle, "POST", "/api/reservations").block()).isTrue();
        assertThat(idempotence.reserver(utilisateur, cle, "POST", "/api/reservations").block()).isFalse();
        assertThat(idempotence.lire(utilisateur, cle).block().enCours()).isTrue();

        byte[] corps = "{\"id\":5}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        idempotence.terminer(utilisateur, cle, 201, "application/json", corps).block();
        var memorisee = idempotence.lire(utilisateur, cle).block();
        assertThat(memorisee.enCours()).isFalse();
        assertThat(memorisee.codeHttp()).isEqualTo(201);
        assertThat(memorisee.corps()).isEqualTo(corps);

        // Une autre personne peut employer la même clé sans collision.
        assertThat(idempotence.reserver(utilisateur + 1, cle, "POST", "/api/reservations").block()).isTrue();

        java.time.Instant demain = java.time.Instant.now().plus(java.time.Duration.ofDays(1));
        assertThat(idempotence.purger(demain, demain).block()).isGreaterThanOrEqualTo(2);
        assertThat(idempotence.lire(utilisateur, cle).block()).isNull();
    }

    private static EvenementAudit evenement(UUID id, String correlationId) {
        return new EvenementAudit(id, "123", "PATIENT", "OFFICINE",
                UUID.randomUUID().toString(), "RESERVATION", UUID.randomUUID().toString(),
                "RESERVATION_CREEE", null, "OUVERTE", java.time.Instant.now(), correlationId);
    }

    private long compteAudit(UUID id) {
        return db.sql("SELECT count(*) AS nombre FROM journal_audit WHERE id = :id")
                .bind("id", id)
                .map((row, metadata) -> row.get("nombre", Long.class))
                .one().block();
    }

    private String lireTeteAudit() {
        return db.sql("SELECT derniere_empreinte FROM journal_audit_chaine WHERE singleton = TRUE")
                .map((row, metadata) -> row.get("derniere_empreinte", String.class))
                .one().block();
    }

    private String lireNomPharmacie() {
        return db.sql("SELECT nom FROM pharmacie WHERE id = :id")
                .bind("id", officine.getId())
                .map((row, metadata) -> row.get("nom", String.class))
                .one().block();
    }
}
