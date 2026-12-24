package com.yowyob.proxymedoc.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockAuthentication;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.springSecurity;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import com.yowyob.proxymedoc.adapter.in.web.security.ConvertisseurJetons;
import com.yowyob.proxymedoc.adapter.in.web.security.JetonAuthentifie;
import com.yowyob.proxymedoc.adapter.in.web.security.SessionUtilisateur;
import com.yowyob.proxymedoc.application.port.in.ConformiteUseCase;
import com.yowyob.proxymedoc.application.port.in.ExportsOfficineUseCase;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.application.port.in.SignalementsUseCase;
import com.yowyob.proxymedoc.application.port.in.StatistiquesUseCase;
import com.yowyob.proxymedoc.domain.model.Fixtures;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.RoleOfficine;
import com.yowyob.proxymedoc.domain.model.Signalement;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.service.Csv;
import reactor.core.publisher.Mono;

/**
 * Bloc 7 : règles d'accès des routes d'administration et de conformité, de bout en bout dans le
 * contexte Spring (filtres de sécurité, contrôleurs, erreurs). Cas d'usage simulés.
 */
@SpringBootTest(properties = {
        "spring.liquibase.enabled=false",
        "app.security.kernel-jwks-uri=http://localhost:9/jwks.json",
        "app.dev-auth.enabled=false",
        "app.demo-data.enabled=false",
        "app.evenements.distribution.enabled=false",
})
class SecurityRulesBloc7Test {

    @Autowired
    private ApplicationContext context;

    @MockitoBean private ConformiteUseCase conformite;
    @MockitoBean private ExportsOfficineUseCase exports;
    @MockitoBean private SignalementsUseCase signalements;
    @MockitoBean private StatistiquesUseCase statistiques;

    private WebTestClient client;

    private final Utilisateur patient = Fixtures.patient(1);
    private final Utilisateur titulaire = Fixtures.pharmacien(2, 10L);
    private final Utilisateur admin = Fixtures.admin(3);
    private final Utilisateur medecin = Fixtures.medecin(4);
    private final Utilisateur preparateur = Fixtures.patient(5).enContexte(Role.PHARMACIE, 10L, RoleOfficine.PREPARATEUR);

    @BeforeEach
    void setUp() {
        client = WebTestClient.bindToApplicationContext(context).apply(springSecurity()).configureClient().build();
    }

    private WebTestClient en(Utilisateur u) {
        return client.mutateWith(mockAuthentication(new JetonAuthentifie(
                new SessionUtilisateur("sub-" + u.getId(), u.getEmail(), u, "jeton"), ConvertisseurJetons.autorites(u))));
    }

    @Test
    void lExportEtLEffacementSontReservesAuPatient() {
        client.get().uri("/api/patients/me/export").exchange().expectStatus().isUnauthorized();
        for (Utilisateur autre : List.of(titulaire, admin, medecin, preparateur)) {
            en(autre).get().uri("/api/patients/me/export").exchange().expectStatus().isForbidden();
            en(autre).post().uri("/api/patients/me/effacement").exchange().expectStatus().isForbidden();
        }
    }

    @Test
    void lesDemandesDEffacementSeTraitentParLAdminSeulement() {
        for (Utilisateur autre : List.of(patient, titulaire, medecin)) {
            en(autre).get().uri("/api/admin/effacements").exchange().expectStatus().isForbidden();
            en(autre).post().uri("/api/admin/effacements/6/decider").contentType(MediaType.APPLICATION_JSON)
                    .bodyValue("{\"decision\":\"ACCEPTER\",\"motif\":\"x\"}").exchange().expectStatus().isForbidden();
        }
        when(conformite.effacements(any(), any(), any(), any())).thenReturn(Mono.just(new Page<>(List.of(), 0, 20, 0)));
        en(admin).get().uri("/api/admin/effacements").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.total").isEqualTo(0);
    }

    @Test
    void lesExportsCsvSontReservesAuTitulaire() {
        en(preparateur).get().uri("/api/officine/exports/stock.csv").exchange().expectStatus().isForbidden();
        en(patient).get().uri("/api/officine/exports/stock.csv").exchange().expectStatus().isForbidden();
        en(admin).get().uri("/api/officine/exports/recus.csv").exchange().expectStatus().isForbidden();

        when(exports.stockCsv(any())).thenReturn(Mono.just(Csv.document(List.of("a"), List.of())));
        en(titulaire).get().uri("/api/officine/exports/stock.csv").exchange().expectStatus().isOk()
                .expectHeader().contentTypeCompatibleWith("text/csv")
                .expectHeader().value("Content-Disposition", v -> assertThat(v).contains("attachment").contains(".csv"));
    }

    @Test
    void lePatientSignaleEtLOfficineTraiteSansVoirQuiASignale() {
        en(titulaire).post().uri("/api/signalements").contentType(MediaType.APPLICATION_JSON).bodyValue("{}")
                .exchange().expectStatus().isForbidden();
        en(patient).get().uri("/api/officine/signalements").exchange().expectStatus().isForbidden();

        Signalement s = Signalement.signaler(patient, 10L, Signalement.Type.PRIX, null, "Prix faux", LocalDateTime.now());
        s.setId(9L);
        when(signalements.deMonOfficine(any(), any(), any(), any())).thenReturn(Mono.just(new Page<>(List.of(s), 0, 20, 1)));
        en(preparateur).get().uri("/api/officine/signalements").exchange().expectStatus().isOk()
                .expectBody()
                .jsonPath("$.contenu[0].id").isEqualTo(9)
                .jsonPath("$.contenu[0].patientId").doesNotExist()
                .jsonPath("$.contenu[0].pharmacieId").doesNotExist();
    }

    @Test
    void unCompteAnonymiseNePeutPlusRienFaire() {
        Utilisateur efface = Fixtures.patient(7);
        efface.anonymiser(LocalDateTime.now());
        assertThat(ConvertisseurJetons.autorites(efface)).isEmpty();
        en(efface).get().uri("/api/patients/me").exchange().expectStatus().isForbidden();
        en(efface).get().uri("/api/auth/me").exchange().expectStatus().isForbidden()
                .expectBody().jsonPath("$.message").value(m -> assertThat((String) m).contains("supprimé"));
        en(efface).get().uri("/api/notifications/me").exchange().expectStatus().isForbidden();
    }

    @Test
    void leTableauDeBordResteReserveALAdmin() {
        en(patient).get().uri("/api/admin/stats").exchange().expectStatus().isForbidden();
        when(statistiques.statistiques()).thenReturn(Mono.just(Map.of("patients", 12, "masques", List.of("medecins"))));
        en(admin).get().uri("/api/admin/stats").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.masques[0]").isEqualTo("medecins");
    }
}
