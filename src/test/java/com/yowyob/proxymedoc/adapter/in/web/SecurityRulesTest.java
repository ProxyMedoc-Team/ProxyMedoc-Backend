package com.yowyob.proxymedoc.adapter.in.web;

import com.yowyob.proxymedoc.application.port.in.HabilitationsUseCase;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockAuthentication;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.springSecurity;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import com.yowyob.proxymedoc.adapter.in.web.security.JetonAuthentifie;
import com.yowyob.proxymedoc.adapter.in.web.security.SessionUtilisateur;
import com.yowyob.proxymedoc.application.port.in.CatalogueUseCase;
import com.yowyob.proxymedoc.application.port.in.GeocodageUseCase;
import com.yowyob.proxymedoc.application.port.in.HorairesUseCase;
import com.yowyob.proxymedoc.application.port.in.OffresUseCase;
import com.yowyob.proxymedoc.application.port.in.NotificationsUseCase;
import com.yowyob.proxymedoc.application.port.in.OrdonnancesUseCase;
import com.yowyob.proxymedoc.application.port.in.PharmaciesUseCase;
import com.yowyob.proxymedoc.application.port.in.PharmaciesUseCase.PharmacieDetaillee;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsUseCase;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsUseCase.PrescriptionDetaillee;
import com.yowyob.proxymedoc.application.port.in.ProfilsUseCase;
import com.yowyob.proxymedoc.application.port.in.RechercheOffresUseCase;
import com.yowyob.proxymedoc.application.port.in.ReservationsUseCase;
import com.yowyob.proxymedoc.application.port.in.StatistiquesUseCase;
import com.yowyob.proxymedoc.application.port.out.JournalAuditPort;
import com.yowyob.proxymedoc.domain.model.VerificationAudit;
import com.yowyob.proxymedoc.domain.exception.ConflitVersionException;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.exception.RessourceMasqueeException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.EtatPrescription;
import com.yowyob.proxymedoc.domain.model.Fixtures;
import com.yowyob.proxymedoc.domain.model.Prescription;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Règles d'accès de bout en bout dans le contexte Spring (filtres de sécurité, contrôleurs,
 * gestion des erreurs). Les cas d'usage sont simulés : ni base de données ni Kernel.
 */
@SpringBootTest(properties = {
        "spring.liquibase.enabled=false",
        "app.security.kernel-jwks-uri=http://localhost:9/jwks.json",
        "app.dev-auth.enabled=false",
        "app.demo-data.enabled=false",
})
class SecurityRulesTest {

    @Autowired
    private ApplicationContext context;

    @MockitoBean private PharmaciesUseCase pharmacies;
    @MockitoBean private CatalogueUseCase catalogue;
    @MockitoBean private ReservationsUseCase reservations;
    @MockitoBean private OrdonnancesUseCase ordonnances;
    @MockitoBean private NotificationsUseCase notifications;
    @MockitoBean private StatistiquesUseCase statistiques;
    @MockitoBean private GeocodageUseCase geocodage;
    @MockitoBean private RechercheOffresUseCase recherche;
    @MockitoBean private ProfilsUseCase profils;
    @MockitoBean private PrescriptionsUseCase prescriptions;
    @MockitoBean private OffresUseCase offres;
    @MockitoBean private HorairesUseCase horaires;
    @MockitoBean private HabilitationsUseCase habilitations;
    @MockitoBean private com.yowyob.proxymedoc.application.port.out.HabilitationPort habilitationPort;
    @MockitoBean private JournalAuditPort journalAudit;
    @MockitoBean private com.yowyob.proxymedoc.application.port.in.PersonnelUseCase personnel;
    @MockitoBean private com.yowyob.proxymedoc.application.port.in.ContextesUseCase contextes;

    private WebTestClient client;

    @BeforeEach
    void setUp() {
        client = WebTestClient.bindToApplicationContext(context).apply(springSecurity()).configureClient().build();
        when(horaires.etats(any())).thenReturn(Mono.just(Map.of()));
    }

    private static JetonAuthentifie session(Utilisateur u) {
        return new JetonAuthentifie(new SessionUtilisateur("sub-" + u.getId(), u.getEmail(), u, "jeton"),
                com.yowyob.proxymedoc.adapter.in.web.security.ConvertisseurJetons.autorites(u));
    }

    private WebTestClient en(Utilisateur u) {
        return client.mutateWith(mockAuthentication(session(u)));
    }

    private final Utilisateur patient = Fixtures.patient(1);
    private final Utilisateur pharmacien = Fixtures.pharmacien(2, 10L);
    private final Utilisateur admin = Fixtures.admin(3);
    private final Utilisateur medecin = Fixtures.medecin(4);
    /** IDN-06/08 : compte patient, membre de l'officine 10 comme préparateur (contexte actif). */
    private final Utilisateur preparateur = Fixtures.patient(5)
            .enContexte(com.yowyob.proxymedoc.domain.model.Role.PHARMACIE, 10L,
                    com.yowyob.proxymedoc.domain.model.RoleOfficine.PREPARATEUR);

    private PrescriptionDetaillee brouillon() {
        Prescription p = Prescription.creer(medecin, patient, java.time.LocalDateTime.now());
        return new PrescriptionDetaillee(p, List.of(), EtatPrescription.BROUILLON, "Dr Paul Medecin4", "Awa Patient1",
                null, null);
    }

    @Test
    void seulUnMedecinRedigeUneOrdonnance() {
        String corps = "{\"patientId\":1}";
        client.post().uri("/api/prescriptions").contentType(MediaType.APPLICATION_JSON).bodyValue(corps)
                .exchange().expectStatus().isUnauthorized();
        en(patient).post().uri("/api/prescriptions").contentType(MediaType.APPLICATION_JSON).bodyValue(corps)
                .exchange().expectStatus().isForbidden();
        en(pharmacien).post().uri("/api/prescriptions").contentType(MediaType.APPLICATION_JSON).bodyValue(corps)
                .exchange().expectStatus().isForbidden();

        when(prescriptions.creer(any(), eq(1L), any())).thenReturn(Mono.just(brouillon()));
        en(medecin).post().uri("/api/prescriptions").contentType(MediaType.APPLICATION_JSON).bodyValue(corps)
                .exchange().expectStatus().isCreated()
                .expectBody().jsonPath("$.statut").isEqualTo("BROUILLON")
                .jsonPath("$.medecinNom").isEqualTo("Dr Paul Medecin4");
    }

    @Test
    void lAdministrateurNAccedePasAuxOrdonnances() {
        en(admin).get().uri("/api/prescriptions").exchange().expectStatus().isForbidden();
        en(admin).get().uri("/api/prescriptions/" + java.util.UUID.randomUUID()).exchange().expectStatus().isForbidden();
    }

    @Test
    void seulLePatientTransmetSonOrdonnance() {
        String corps = "{\"pharmacieId\":10}";
        java.util.UUID id = java.util.UUID.randomUUID();
        en(medecin).post().uri("/api/prescriptions/" + id + "/partages").contentType(MediaType.APPLICATION_JSON)
                .bodyValue(corps).exchange().expectStatus().isForbidden();
        en(pharmacien).delete().uri("/api/prescriptions/" + id + "/partages/actif").exchange().expectStatus().isForbidden();
    }

    @Test
    void lesConflitsPortentUnCodeDistinct() {
        java.util.UUID id = java.util.UUID.randomUUID();
        when(prescriptions.emettre(eq(id), any(), eq(1L), any()))
                .thenReturn(Mono.error(new ConflitVersionException("modifiée entre-temps")));
        when(prescriptions.emettre(eq(id), any(), eq(2L), any()))
                .thenReturn(Mono.error(new TransitionInterditeException("déjà émise")));

        en(medecin).post().uri("/api/prescriptions/" + id + "/emettre").contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"version\":1}").exchange().expectStatus().isEqualTo(409)
                .expectBody().jsonPath("$.code").isEqualTo("CONFLIT_VERSION");
        en(medecin).post().uri("/api/prescriptions/" + id + "/emettre").contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"version\":2}").exchange().expectStatus().isEqualTo(409)
                .expectBody().jsonPath("$.code").isEqualTo("TRANSITION_INTERDITE");
    }

    @Test
    void unObjetAbsentEtUnObjetTiersOntLaMemeReponse404() {
        java.util.UUID tiers = java.util.UUID.randomUUID();
        java.util.UUID absent = java.util.UUID.randomUUID();
        when(prescriptions.obtenir(eq(tiers), any()))
                .thenReturn(Mono.error(new RessourceMasqueeException("Ordonnance introuvable", "consulter")));
        when(prescriptions.obtenir(eq(absent), any()))
                .thenReturn(Mono.error(new IntrouvableException("Ordonnance introuvable")));

        en(patient).get().uri("/api/prescriptions/" + tiers).exchange()
                .expectStatus().isNotFound()
                .expectBody().jsonPath("$.code").isEqualTo("INTROUVABLE")
                .jsonPath("$.message").isEqualTo("Ordonnance introuvable");
        en(patient).get().uri("/api/prescriptions/" + absent).exchange()
                .expectStatus().isNotFound()
                .expectBody().jsonPath("$.code").isEqualTo("INTROUVABLE")
                .jsonPath("$.message").isEqualTo("Ordonnance introuvable");
    }

    @Test
    void seuleLaPharmacieVerifieUneOrdonnancePapier() {
        en(patient).post().uri("/api/ordonnances-papier/1/verification").contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"resultat\":\"CONFORME\"}").exchange().expectStatus().isForbidden()
                .expectBody().jsonPath("$.code").isEqualTo("ACCES_REFUSE");
        en(pharmacien).post().uri("/api/ordonnances-papier").contentType(MediaType.MULTIPART_FORM_DATA)
                .exchange().expectStatus().isForbidden();
    }

    @Test
    void seulLeMedecinCorrigeUneOrdonnance() {
        java.util.UUID id = java.util.UUID.randomUUID();
        en(patient).post().uri("/api/prescriptions/" + id + "/remplacer").contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{}").exchange().expectStatus().isForbidden();
        en(pharmacien).post().uri("/api/prescriptions/" + id + "/remplacer").contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{}").exchange().expectStatus().isForbidden();

        when(prescriptions.remplacer(eq(id), any(), eq(3L))).thenReturn(Mono.just(brouillon()));
        en(medecin).post().uri("/api/prescriptions/" + id + "/remplacer").contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"version\":3}").exchange().expectStatus().isCreated()
                .expectBody().jsonPath("$.statut").isEqualTo("BROUILLON")
                .jsonPath("$.origine").isEqualTo("ELECTRONIQUE");
    }

    @Test
    void seuleLOfficineTranscritUneOrdonnancePapier() {
        String corps = "{\"lignes\":[{\"referentielId\":5,\"posologie\":\"1 cp\",\"quantite\":2,\"unite\":\"boîte\"}]}";
        for (String route : List.of("/api/ordonnances-papier/8/transcription", "/api/ordonnances/8/transcription")) {
            en(patient).post().uri(route).contentType(MediaType.APPLICATION_JSON).bodyValue(corps)
                    .exchange().expectStatus().isForbidden();
            en(medecin).post().uri(route).contentType(MediaType.APPLICATION_JSON).bodyValue(corps)
                    .exchange().expectStatus().isForbidden();
        }
        en(pharmacien).post().uri("/api/ordonnances-papier/8/transcription").contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"lignes\":[]}").exchange().expectStatus().isBadRequest();

        when(prescriptions.transcrire(eq(8L), any(), any())).thenReturn(Mono.just(brouillon()));
        en(pharmacien).post().uri("/api/ordonnances-papier/8/transcription").contentType(MediaType.APPLICATION_JSON)
                .bodyValue(corps).exchange().expectStatus().isCreated();
    }

    @Test
    void lesMetriquesSontReserveesALAdmin() {
        client.get().uri("/actuator/metrics").exchange().expectStatus().isUnauthorized();
        en(patient).get().uri("/actuator/metrics").exchange().expectStatus().isForbidden();
        en(admin).get().uri("/actuator/metrics").exchange().expectStatus().isOk();
        // Sans base dans ce contexte, la santé vaut 503 : on vérifie seulement qu'elle reste publique.
        client.get().uri("/actuator/health").exchange().expectStatus()
                .value(statut -> org.assertj.core.api.Assertions.assertThat(statut).isNotIn(401, 403));
    }

    @Test
    void laListeDesPharmaciesEstPublique() {
        when(pharmacies.lister(null)).thenReturn(Flux.empty());
        client.get().uri("/api/pharmacies/validated").exchange().expectStatus().isOk();
    }

    @Test
    void seulLAdminChangeLeStatutDUnePharmacie() {
        String corps = "{\"statut\":\"VALIDEE\"}";
        client.patch().uri("/api/pharmacies/10/status").contentType(MediaType.APPLICATION_JSON).bodyValue(corps)
                .exchange().expectStatus().isUnauthorized();
        en(patient).patch().uri("/api/pharmacies/10/status").contentType(MediaType.APPLICATION_JSON).bodyValue(corps)
                .exchange().expectStatus().isForbidden();
        en(pharmacien).patch().uri("/api/pharmacies/10/status").contentType(MediaType.APPLICATION_JSON).bodyValue(corps)
                .exchange().expectStatus().isForbidden();

        Pharmacie validee = Fixtures.pharmacie(10, StatutPharmacie.VALIDEE);
        when(pharmacies.changerStatut(any(), eq(10L), eq("VALIDEE"), any())).thenReturn(Mono.just(validee));
        when(pharmacies.detaillerComplet(validee)).thenReturn(Mono.just(new PharmacieDetaillee(validee, List.of(), true)));
        en(admin).patch().uri("/api/pharmacies/10/status").contentType(MediaType.APPLICATION_JSON).bodyValue(corps)
                .exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.pharmacy.statut").isEqualTo("active");
    }

    @Test
    void lEspaceOfficineEstReserveAuxPharmaciens() {
        client.get().uri("/api/officine/offres").exchange().expectStatus().isUnauthorized();
        en(patient).get().uri("/api/officine/offres").exchange().expectStatus().isForbidden();
        en(admin).get().uri("/api/officine/horaires").exchange().expectStatus().isForbidden();
        en(patient).post().uri("/api/officine/offres/5/mouvements").contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"type\":\"ENTREE\",\"quantite\":1,\"motif\":\"x\"}")
                .exchange().expectStatus().isForbidden();
        when(offres.mesOffres(any(), any(), any(), any(), any()))
                .thenReturn(Mono.just(new com.yowyob.proxymedoc.application.port.in.Page<>(List.of(), 0, 20, 0)));
        en(pharmacien).get().uri("/api/officine/offres").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.total").isEqualTo(0).jsonPath("$.pages").isEqualTo(0);
    }

    @Test
    void unMouvementSansMotifEstRefuseAvantLeCasDUsage() {
        en(pharmacien).post().uri("/api/officine/offres/5/mouvements").contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"type\":\"ENTREE\",\"quantite\":3}")
                .exchange().expectStatus().isBadRequest();
        en(pharmacien).post().uri("/api/officine/offres/5/mouvements").contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"type\":\"VOL\",\"quantite\":3,\"motif\":\"x\"}")
                .exchange().expectStatus().isBadRequest();
    }

    @Test
    void laRechercheLesOffresEtLesGardesSontPubliques() {
        when(recherche.rechercher(any(RechercheOffresUseCase.Criteres.class), any(), any()))
                .thenReturn(Mono.just(new com.yowyob.proxymedoc.application.port.in.Page<>(List.of(), 0, 20, 0)));
        client.get().uri("/api/recherche?q=paracetamol").exchange().expectStatus().isOk();
        when(offres.offresPubliques(10L)).thenReturn(Mono.just(List.of()));
        client.get().uri("/api/pharmacies/10/offres").exchange().expectStatus().isOk();
        when(horaires.deGarde(any())).thenReturn(Mono.just(List.of()));
        client.get().uri("/api/pharmacies/de-garde?date=2026-12-24").exchange().expectStatus().isOk();
    }

    @Test
    void seulLAdminDecideDesGardes() {
        en(pharmacien).post().uri("/api/admin/gardes/7/valider").exchange().expectStatus().isForbidden();
        en(pharmacien).get().uri("/api/admin/gardes").exchange().expectStatus().isForbidden();
        when(horaires.gardes(any(), any()))
                .thenReturn(Mono.just(new com.yowyob.proxymedoc.application.port.in.Page<>(List.of(), 0, 20, 0)));
        en(admin).get().uri("/api/admin/gardes").exchange().expectStatus().isOk();
        en(admin).get().uri("/api/admin/gardes?statut=PERDUE").exchange().expectStatus().isBadRequest();
    }

    @Test
    void unJetonInvalideEstRefuse() {
        client.get().uri("/api/notifications/me").header("Authorization", "Bearer pas-un-jwt")
                .exchange().expectStatus().isUnauthorized();
    }

    @Test
    void lesDocumentsLegauxSontReservesALAdmin() {
        client.get().uri("/uploads/pharmacies/documents/rc.pdf").exchange().expectStatus().isUnauthorized();
        en(pharmacien).get().uri("/uploads/pharmacies/documents/rc.pdf").exchange().expectStatus().isForbidden();
    }

    @Test
    void lesOrdonnancesNeSontJamaisServiesEnStatique() {
        en(patient).get().uri("/uploads/ordonnances/fichiers/x.pdf").exchange().expectStatus().isForbidden();
        en(admin).get().uri("/uploads/ordonnances/fichiers/x.pdf").exchange().expectStatus().isForbidden();
    }

    @Test
    void unPharmacienNeReservePas() {
        en(pharmacien).post().uri("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("medicamentId", 5, "pharmacieId", 10)).exchange().expectStatus().isForbidden();
    }

    @Test
    void lesStatistiquesSontReserveesALAdmin() {
        en(patient).get().uri("/api/admin/stats").exchange().expectStatus().isForbidden();
        when(statistiques.statistiques()).thenReturn(Mono.just(Map.of("patients", 4L)));
        en(admin).get().uri("/api/admin/stats").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.patients").isEqualTo(4);
    }

    @Test
    void unCompteKernelSansProfilDoitTerminerSonInscription() {
        JetonAuthentifie sansProfil = new JetonAuthentifie(new SessionUtilisateur("sub-x", "x@test.cm", null, "jeton"), List.of());
        client.mutateWith(mockAuthentication(sansProfil)).get().uri("/api/notifications/me")
                .exchange().expectStatus().isForbidden()
                .expectBody().jsonPath("$.message").value(m -> org.assertj.core.api.Assertions.assertThat((String) m).contains("Profil ProxyMédoc requis"));
        client.mutateWith(mockAuthentication(sansProfil)).get().uri("/api/auth/me")
                .exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.profilRequis").isEqualTo(true);
    }

    @Test
    void laConnexionEstPubliqueEtValideSesChamps() {
        client.post().uri("/api/auth/login").contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("email", "a@b.cm"))
                .exchange().expectStatus().isBadRequest()
                .expectBody().jsonPath("$.message").isEqualTo("Email ou mot de passe manquant");
    }

    @Test
    void lesErreursDeValidationIndiquentLeChamp() {
        en(patient).post().uri("/api/reservations").contentType(MediaType.APPLICATION_JSON).bodyValue("{\"quantite\":0}")
                .exchange().expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.success").isEqualTo(false)
                .jsonPath("$.errors.medicamentId").isEqualTo("L'ID du médicament est requis");
    }

    // ------------------------------------------------------------------ Bloc 1

    @Test
    void lAgrementDesOfficinesEstReserveALAdmin() {
        client.get().uri("/api/admin/pharmacies").exchange().expectStatus().isUnauthorized();
        en(pharmacien).get().uri("/api/admin/pharmacies").exchange().expectStatus().isForbidden();
        en(pharmacien).post().uri("/api/admin/pharmacies/10/valider").exchange().expectStatus().isForbidden();
        en(patient).post().uri("/api/admin/pharmacies/10/suspendre").contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"motif\":\"x\"}").exchange().expectStatus().isForbidden();

        when(pharmacies.parStatut(any(), any()))
                .thenReturn(Mono.just(new com.yowyob.proxymedoc.application.port.in.Page<>(List.of(Fixtures.pharmacie(10, StatutPharmacie.EN_ATTENTE)), 0, 20, 1)));
        en(admin).get().uri("/api/admin/pharmacies").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.contenu[0].id").isEqualTo(10).jsonPath("$.total").isEqualTo(1);

        Pharmacie suspendue = Fixtures.pharmacie(10, StatutPharmacie.SUSPENDUE);
        suspendue.setMotifStatut("Agrément expiré");
        when(pharmacies.deciderAgrement(any(), eq(10L), eq(com.yowyob.proxymedoc.domain.model.DecisionAgrement.SUSPENDRE),
                eq("Agrément expiré"))).thenReturn(Mono.just(suspendue));
        en(admin).post().uri("/api/admin/pharmacies/10/suspendre").contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"motif\":\"Agrément expiré\"}").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.statut").isEqualTo("SUSPENDUE").jsonPath("$.motifStatut").isEqualTo("Agrément expiré");
    }

    @Test
    void seulsLesProfessionnelsDemandentUneHabilitation() {
        en(patient).post().uri("/api/habilitations").contentType(MediaType.MULTIPART_FORM_DATA)
                .bodyValue(new org.springframework.util.LinkedMultiValueMap<>()).exchange().expectStatus().isForbidden();
        en(admin).post().uri("/api/habilitations").contentType(MediaType.MULTIPART_FORM_DATA)
                .bodyValue(new org.springframework.util.LinkedMultiValueMap<>()).exchange().expectStatus().isForbidden();
        client.get().uri("/api/habilitations/me").exchange().expectStatus().isUnauthorized();
    }

    @Test
    void lesDecisionsEtLesPiecesDHabilitationSontReserveesALAdmin() {
        en(medecin).get().uri("/api/admin/habilitations").exchange().expectStatus().isForbidden();
        en(medecin).post().uri("/api/admin/habilitations/1/valider").contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"dateExpiration\":\"2030-01-01\"}").exchange().expectStatus().isForbidden();
        en(medecin).get().uri("/api/admin/habilitations/1/pieces/1").exchange().expectStatus().isForbidden();
        // Les fichiers eux-mêmes ne sont jamais servis directement, même à l'admin.
        en(admin).get().uri("/uploads/habilitations/pieces/x.pdf").exchange().expectStatus().isForbidden();
        client.get().uri("/uploads/habilitations/pieces/x.pdf").exchange().expectStatus().isUnauthorized();
    }

    @Test
    void leProfilPatientEstReserveAuPatient() {
        client.get().uri("/api/patients/me").exchange().expectStatus().isUnauthorized();
        en(pharmacien).get().uri("/api/patients/me").exchange().expectStatus().isForbidden();
        en(patient).get().uri("/api/patients/me").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.id").isEqualTo(1).jsonPath("$.email").exists();
    }

    @Test
    void seulUnPatientDemandeLOuvertureDUneOfficine() {
        client.post().uri("/api/pharmacies").contentType(MediaType.MULTIPART_FORM_DATA)
                .bodyValue(new org.springframework.util.LinkedMultiValueMap<>()).exchange().expectStatus().isUnauthorized();
        en(pharmacien).post().uri("/api/pharmacies").contentType(MediaType.MULTIPART_FORM_DATA)
                .bodyValue(new org.springframework.util.LinkedMultiValueMap<>()).exchange().expectStatus().isForbidden();
        en(medecin).post().uri("/api/pharmacies").contentType(MediaType.MULTIPART_FORM_DATA)
                .bodyValue(new org.springframework.util.LinkedMultiValueMap<>()).exchange().expectStatus().isForbidden();
        client.get().uri("/api/pharmacies/mes-demandes").exchange().expectStatus().isUnauthorized();
        when(profils.mesDemandesOfficine(any())).thenReturn(Mono.just(List.of(Fixtures.pharmacie(10, StatutPharmacie.EN_ATTENTE))));
        en(patient).get().uri("/api/pharmacies/mes-demandes").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$[0].statut").isEqualTo("EN_ATTENTE");
    }

    // ------------------------------------------------------------------ IDN-06 / IDN-08

    @Test
    void seulLeTitulaireGereLePersonnel() {
        when(personnel.personnel(any())).thenReturn(Mono.just(List.of()));
        client.get().uri("/api/officine/personnel").exchange().expectStatus().isUnauthorized();
        en(patient).get().uri("/api/officine/personnel").exchange().expectStatus().isForbidden();
        en(preparateur).get().uri("/api/officine/personnel").exchange().expectStatus().isForbidden();
        en(preparateur).post().uri("/api/officine/personnel").contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"email\":\"x@test.cm\"}").exchange().expectStatus().isForbidden();
        en(preparateur).delete().uri("/api/officine/personnel/3").exchange().expectStatus().isForbidden();
        en(admin).get().uri("/api/officine/personnel").exchange().expectStatus().isForbidden();
        en(pharmacien).get().uri("/api/officine/personnel").exchange().expectStatus().isOk();
    }

    @Test
    void lePreparateurGereLesOffresMaisPasLeProfilNiLesHorairesNiLesOrdonnances() {
        // Offres et stock : ouverts au préparateur (le cas d'usage répond, ici simulé vide).
        when(offres.mesOffres(any(), any(), any(), any(), any())).thenReturn(Mono.empty());
        en(preparateur).get().uri("/api/officine/offres").exchange().expectStatus().value(s -> org.assertj.core.api.Assertions.assertThat(s).isNotIn(401, 403));
        // Réservé au titulaire.
        en(preparateur).put().uri("/api/pharmacies/me").contentType(MediaType.APPLICATION_JSON).bodyValue("{}")
                .exchange().expectStatus().isForbidden();
        en(preparateur).put().uri("/api/officine/horaires").contentType(MediaType.APPLICATION_JSON).bodyValue("{}")
                .exchange().expectStatus().isForbidden();
        en(preparateur).post().uri("/api/officine/gardes").contentType(MediaType.APPLICATION_JSON).bodyValue("{}")
                .exchange().expectStatus().isForbidden();
        en(preparateur).delete().uri("/api/officine/horaires/exceptions/1").exchange().expectStatus().isForbidden();
        en(preparateur).post().uri("/api/ordonnances-papier/8/transcription").contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"lignes\":[]}").exchange().expectStatus().isForbidden();
        en(preparateur).get().uri("/api/prescriptions").exchange().expectStatus().isForbidden();
        en(preparateur).post().uri("/api/habilitations").exchange().expectStatus().isForbidden();
    }

    @Test
    void lesInvitationsEtLesContextesDemandentUneSession() {
        client.get().uri("/api/invitations/me").exchange().expectStatus().isUnauthorized();
        client.get().uri("/api/auth/contextes").exchange().expectStatus().isUnauthorized();
        client.post().uri("/api/auth/contexte").exchange().expectStatus().isUnauthorized();
        when(personnel.mesInvitations(any())).thenReturn(Mono.just(List.of()));
        en(patient).get().uri("/api/invitations/me").exchange().expectStatus().isOk();
        when(contextes.contextes(any())).thenReturn(Mono.just(List.of()));
        en(preparateur).get().uri("/api/auth/contextes").exchange().expectStatus().isOk();
    }

    @Test
    void verificationAuditEstReserveeAAdminEtConsultationAuPerimetreDesRolesPrevus() {
        when(journalAudit.verifierIntegrite()).thenReturn(Mono.just(new VerificationAudit(true, 0, null, null)));
        when(journalAudit.consulter(any(), any())).thenReturn(Mono.just(
                new com.yowyob.proxymedoc.application.port.in.Page<>(List.of(), 0, 20, 0)));

        client.get().uri("/api/admin/audit/verification").exchange().expectStatus().isUnauthorized();
        en(patient).get().uri("/api/admin/audit/verification").exchange().expectStatus().isForbidden();
        en(admin).get().uri("/api/admin/audit/verification").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.valide").isEqualTo(true);

        en(medecin).get().uri("/api/audit").exchange().expectStatus().isForbidden();
        en(patient).get().uri("/api/audit").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.total").isEqualTo(0);
    }
}
