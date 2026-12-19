package com.yowyob.proxymedoc.adapter.in.web;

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
import com.yowyob.proxymedoc.domain.exception.ConflitVersionException;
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

    private WebTestClient client;

    @BeforeEach
    void setUp() {
        client = WebTestClient.bindToApplicationContext(context).apply(springSecurity()).configureClient().build();
        when(horaires.etats(any())).thenReturn(Mono.just(Map.of()));
    }

    private static JetonAuthentifie session(Utilisateur u) {
        return new JetonAuthentifie(new SessionUtilisateur("sub-" + u.getId(), u.getEmail(), u, "jeton"),
                List.of(new SimpleGrantedAuthority("ROLE_" + u.getRole().name())));
    }

    private WebTestClient en(Utilisateur u) {
        return client.mutateWith(mockAuthentication(session(u)));
    }

    private final Utilisateur patient = Fixtures.patient(1);
    private final Utilisateur pharmacien = Fixtures.pharmacien(2, 10L);
    private final Utilisateur admin = Fixtures.admin(3);
    private final Utilisateur medecin = Fixtures.medecin(4);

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
        when(pharmacies.changerStatut(eq(10L), eq("VALIDEE"), any())).thenReturn(Mono.just(validee));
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
}
