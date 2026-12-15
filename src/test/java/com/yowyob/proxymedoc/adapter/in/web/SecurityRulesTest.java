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
import com.yowyob.proxymedoc.application.port.in.NotificationsUseCase;
import com.yowyob.proxymedoc.application.port.in.OrdonnancesUseCase;
import com.yowyob.proxymedoc.application.port.in.PharmaciesUseCase;
import com.yowyob.proxymedoc.application.port.in.PharmaciesUseCase.PharmacieDetaillee;
import com.yowyob.proxymedoc.application.port.in.ProfilsUseCase;
import com.yowyob.proxymedoc.application.port.in.RechercheOffresUseCase;
import com.yowyob.proxymedoc.application.port.in.ReservationsUseCase;
import com.yowyob.proxymedoc.application.port.in.StatistiquesUseCase;
import com.yowyob.proxymedoc.domain.model.Fixtures;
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

    private WebTestClient client;

    @BeforeEach
    void setUp() {
        client = WebTestClient.bindToApplicationContext(context).apply(springSecurity()).configureClient().build();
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
        when(pharmacies.detailler(validee)).thenReturn(Mono.just(new PharmacieDetaillee(validee, List.of())));
        en(admin).patch().uri("/api/pharmacies/10/status").contentType(MediaType.APPLICATION_JSON).bodyValue(corps)
                .exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.pharmacy.statut").isEqualTo("active");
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
