package com.yowyob.proxymedoc.adapter.in.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import com.yowyob.proxymedoc.application.port.in.HabilitationsUseCase;
import com.yowyob.proxymedoc.application.port.in.CatalogueUseCase;
import com.yowyob.proxymedoc.application.port.in.GeocodageUseCase;
import com.yowyob.proxymedoc.application.port.in.HorairesUseCase;
import com.yowyob.proxymedoc.application.port.in.OffresUseCase;
import com.yowyob.proxymedoc.application.port.in.NotificationsUseCase;
import com.yowyob.proxymedoc.application.port.in.OrdonnancesUseCase;
import com.yowyob.proxymedoc.application.port.in.PharmaciesUseCase;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsUseCase;
import com.yowyob.proxymedoc.application.port.in.ProfilsUseCase;
import com.yowyob.proxymedoc.application.port.in.RechercheOffresUseCase;
import com.yowyob.proxymedoc.application.port.in.ReservationsUseCase;
import com.yowyob.proxymedoc.application.port.in.StatistiquesUseCase;
import com.yowyob.proxymedoc.application.port.out.IdentiteKernelPort;
import com.yowyob.proxymedoc.application.port.out.IdentiteKernelPort.Canal;
import com.yowyob.proxymedoc.application.port.out.IdentiteKernelPort.Verification;
import reactor.core.publisher.Mono;

/**
 * Limite des renvois de vérification de bout en bout : le 429 part AVANT l'appel au Kernel
 * (simulé ici : aucun SMS réel), avec l'en-tête Retry-After.
 */
@SpringBootTest(properties = {
        "spring.liquibase.enabled=false",
        "app.security.kernel-jwks-uri=http://localhost:9/jwks.json",
        "app.dev-auth.enabled=false",
        "app.demo-data.enabled=false",
        "app.verification.renvoi.delai-min-secondes=60",
})
class RenvoiVerificationLimiteTest {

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
    @MockitoBean private com.yowyob.proxymedoc.application.port.in.PersonnelUseCase personnel;
    @MockitoBean private com.yowyob.proxymedoc.application.port.in.ContextesUseCase contextes;
    @MockitoBean private IdentiteKernelPort identite;

    @Test
    void leDeuxiemeRenvoiImmediatEstRefuseSansAppelerLeKernel() {
        when(identite.envoyerVerification(any(), any(), any()))
                .thenReturn(Mono.just(new Verification(Canal.TELEPHONE, "defi", 300, null)));
        WebTestClient client = WebTestClient.bindToApplicationContext(context).configureClient().build();
        Map<String, Object> corps = Map.of("canal", "telephone", "telephone", "+237 699 12 34 56");

        client.post().uri("/api/auth/verify/renvoyer").contentType(MediaType.APPLICATION_JSON).bodyValue(corps)
                .exchange().expectStatus().isOk();
        client.post().uri("/api/auth/verify/renvoyer").contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("canal", "sms", "telephone", "699123456"))
                .exchange()
                .expectStatus().isEqualTo(429)
                .expectHeader().exists("Retry-After")
                .expectBody().jsonPath("$.code").isEqualTo("TROP_DE_DEMANDES");

        verify(identite, times(1)).envoyerVerification(any(), any(), any());
    }
}
