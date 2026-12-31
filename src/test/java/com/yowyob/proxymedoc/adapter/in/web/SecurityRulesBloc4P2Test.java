package com.yowyob.proxymedoc.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockAuthentication;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.springSecurity;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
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
import com.yowyob.proxymedoc.application.service.RemplacementRecuService;
import com.yowyob.proxymedoc.application.service.ReorientationService;
import com.yowyob.proxymedoc.application.service.SuiviReservationService;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.model.Fixtures;
import com.yowyob.proxymedoc.domain.model.Reservation;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.RoleOfficine;
import com.yowyob.proxymedoc.domain.model.StatutReservation;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/** Bloc 4 (P2) : règles d'accès de la réorientation, de la correction et du PDF des reçus. */
@SpringBootTest(properties = {
        "spring.liquibase.enabled=false",
        "app.security.kernel-jwks-uri=http://localhost:9/jwks.json",
        "app.dev-auth.enabled=false",
        "app.demo-data.enabled=false",
        "app.evenements.distribution.enabled=false",
})
class SecurityRulesBloc4P2Test {

    @Autowired
    private ApplicationContext context;

    @MockitoBean private ReorientationService reorientations;
    @MockitoBean private RemplacementRecuService remplacements;
    @MockitoBean private SuiviReservationService suivi;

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
    void seulLePatientReoriente() {
        client.post().uri("/api/reservations/7/reorienter").contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"pharmacieId\":11}").exchange().expectStatus().isUnauthorized();
        for (Utilisateur autre : List.of(titulaire, admin, medecin, preparateur)) {
            en(autre).post().uri("/api/reservations/7/reorienter").contentType(MediaType.APPLICATION_JSON)
                    .bodyValue("{\"pharmacieId\":11}").exchange().expectStatus().isForbidden();
        }

        Reservation nouvelle = new Reservation();
        nouvelle.setId(8L);
        nouvelle.setStatut(StatutReservation.EN_ATTENTE);
        nouvelle.setDateExpiration(LocalDate.now().plusDays(7));
        when(reorientations.reorienter(eq(7L), any(), eq(11L), any())).thenReturn(Mono.just(nouvelle));
        en(patient).post().uri("/api/reservations/7/reorienter").contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"pharmacieId\":11}").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.id").isEqualTo(8).jsonPath("$.statut").isEqualTo("EN_ATTENTE");
    }

    @Test
    void seulLeTitulaireCorrigeUnRecu() {
        String corps = "{\"motif\":\"Erreur de mode\",\"mode\":\"MOBILE_MONEY\"}";
        for (Utilisateur autre : List.of(patient, admin, medecin, preparateur)) {
            en(autre).post().uri("/api/recus/5/remplacer").contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(corps).exchange().expectStatus().isForbidden();
        }

        when(remplacements.remplacer(eq(5L), any(), any(), any(), any())).thenReturn(Mono.just(6L));
        en(titulaire).post().uri("/api/recus/5/remplacer").contentType(MediaType.APPLICATION_JSON)
                .bodyValue(corps).exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.id").isEqualTo(6).jsonPath("$.remplace").isEqualTo(5);
    }

    @Test
    void lePdfDuRecuEstUnVraiPdf() {
        when(suivi.recu(eq(5L), any())).thenReturn(Mono.just(Map.of(
                "numero", "REC-10-2026-000001",
                "pharmacie_nom", "Pharmacie du Centre",
                "emis_le", LocalDateTime.of(2026, 12, 31, 10, 0),
                "lignes", List.of(Map.of("produit", "Amoxicilline 500 mg", "quantite", 2, "prix_unitaire", 1500)),
                "montant", 3000,
                "mode_reglement", "ESPECES")));

        byte[] pdf = en(patient).get().uri("/api/recus/5/pdf").exchange().expectStatus().isOk()
                .expectHeader().contentType(MediaType.APPLICATION_PDF)
                .expectHeader().value("Content-Disposition",
                        v -> assertThat(v).contains("attachment").contains("REC-10-2026-000001.pdf"))
                .expectHeader().valueEquals("Cache-Control", "no-store")
                .expectBody(byte[].class).returnResult().getResponseBody();

        String texte = new String(pdf, StandardCharsets.ISO_8859_1);
        assertThat(texte).startsWith("%PDF-1.4").endsWith("%%EOF\n").contains("Amoxicilline 500 mg").contains("3000 XAF");
    }

    @Test
    void lePdfDuRecuDUnTiersEstIntrouvable() {
        client.get().uri("/api/recus/5/pdf").exchange().expectStatus().isUnauthorized();
        when(suivi.recu(anyLong(), any())).thenReturn(Mono.error(new IntrouvableException("Reçu introuvable")));
        en(patient).get().uri("/api/recus/5/pdf").exchange().expectStatus().isNotFound();
    }
}
