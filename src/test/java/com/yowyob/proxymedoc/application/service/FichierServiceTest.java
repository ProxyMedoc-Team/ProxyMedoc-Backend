package com.yowyob.proxymedoc.application.service;

import static com.yowyob.proxymedoc.domain.model.Fixtures.admin;
import static com.yowyob.proxymedoc.domain.model.Fixtures.medecin;
import static com.yowyob.proxymedoc.domain.model.Fixtures.patient;
import static com.yowyob.proxymedoc.domain.model.Fixtures.pharmacie;
import static com.yowyob.proxymedoc.domain.model.Fixtures.pharmacien;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.application.port.out.HabilitationRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.OrdonnanceRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockageFichiersPort;
import com.yowyob.proxymedoc.application.port.out.StockageFichiersPort.FichierStocke;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.exception.RessourceMasqueeException;
import com.yowyob.proxymedoc.domain.model.Habilitation;
import com.yowyob.proxymedoc.domain.model.Ordonnance;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.TypeHabilitation;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class FichierServiceTest {

    private final Instant maintenant = Instant.parse("2026-12-30T10:00:00Z");
    private OrdonnanceRepositoryPort ordonnances;
    private HabilitationRepositoryPort habilitations;
    private PharmacieRepositoryPort pharmacies;
    private StockageFichiersPort fichiers;
    private AuditMetierTestSupport.Capture audit;
    private FichierService service;

    @BeforeEach
    void setUp() {
        ordonnances = mock(OrdonnanceRepositoryPort.class);
        habilitations = mock(HabilitationRepositoryPort.class);
        pharmacies = mock(PharmacieRepositoryPort.class);
        fichiers = mock(StockageFichiersPort.class);
        audit = AuditMetierTestSupport.capturer();
        Clock horloge = Clock.fixed(maintenant, ZoneOffset.UTC);
        service = new FichierService(ordonnances, habilitations, pharmacies, fichiers, audit.audit(),
                new SignatureLiens("secret", horloge), Duration.ofMinutes(5), horloge);

        Ordonnance o = Ordonnance.envoyer(5L, 10L, "/uploads/ordonnances/fichiers/o.pdf");
        o.setId(7L);
        when(ordonnances.findById(7L)).thenReturn(Mono.just(o));
        when(ordonnances.findById(8L)).thenReturn(Mono.empty());
        when(fichiers.lire("/uploads/ordonnances/fichiers/o.pdf"))
                .thenReturn(Mono.just(new FichierStocke(new byte[]{1, 2}, "application/pdf")));
    }

    @Test
    void lePatientObtientUnLienCourtAuditeQuiDonneLeFichier() {
        var lien = service.lien(patient(5), "ordonnance-7").block();
        assertThat(lien.expireLe()).isEqualTo(maintenant.plus(Duration.ofMinutes(5)));
        assertThat(lien.url()).startsWith(FichierService.ROUTE_TELECHARGEMENT);
        assertThat(audit.evenements()).singleElement().satisfies(e -> {
            assertThat(e.action()).isEqualTo("FICHIER_LIEN_EMIS");
            assertThat(e.objetType()).isEqualTo("ORDONNANCE_PAPIER");
            assertThat(e.objetId()).isEqualTo("7");
        });

        String jeton = lien.url().substring(FichierService.ROUTE_TELECHARGEMENT.length());
        assertThat(service.telecharger(jeton).block().contentType()).isEqualTo("application/pdf");
    }

    @Test
    void laPharmacieDestinataireAussiMaisPasUnTiers() {
        assertThat(service.lien(pharmacien(3, 10L), "ordonnance-7").block()).isNotNull();
        StepVerifier.create(service.lien(patient(6), "ordonnance-7")).expectError(RessourceMasqueeException.class).verify();
        StepVerifier.create(service.lien(pharmacien(4, 11L), "ordonnance-7")).expectError(RessourceMasqueeException.class).verify();
        StepVerifier.create(service.lien(patient(5), "ordonnance-8")).expectError(IntrouvableException.class).verify();
    }

    @Test
    void unIdentifiantInconnuOuUnJetonInvalideRepond404() {
        StepVerifier.create(service.lien(patient(5), "../../etc/passwd")).expectError(IntrouvableException.class).verify();
        StepVerifier.create(service.telecharger("faux.123.jeton")).expectError(IntrouvableException.class).verify();
    }

    @Test
    void lesPiecesDHabilitationSontReserveesAuDemandeurEtALAdmin() {
        Habilitation h = Habilitation.demander(medecin(20), TypeHabilitation.MEDECIN, "ONMC-1",
                List.of("/uploads/habilitations/pieces/a.pdf"), LocalDateTime.now());
        h.setId(30L);
        when(habilitations.findById(30L)).thenReturn(Mono.just(h));

        assertThat(service.lien(medecin(20), "habilitation-30-1").block()).isNotNull();
        assertThat(service.lien(admin(1), "habilitation-30-1").block()).isNotNull();
        StepVerifier.create(service.lien(medecin(21), "habilitation-30-1")).expectError(RessourceMasqueeException.class).verify();
        StepVerifier.create(service.lien(admin(1), "habilitation-30-2")).expectError(IntrouvableException.class).verify();
    }

    @Test
    void lesDocumentsDAgrementSontReservesALAdminAuDemandeurEtAuTitulaire() {
        Pharmacie p = pharmacie(10, StatutPharmacie.EN_ATTENTE);
        p.setDemandeurId(5L);
        p.setAgrementMinsante("/uploads/pharmacies/documents/agrement.pdf");
        when(pharmacies.findById(10L)).thenReturn(Mono.just(p));

        assertThat(service.lien(admin(1), "pharmacie-10-agrement").block()).isNotNull();
        assertThat(service.lien(patient(5), "pharmacie-10-agrement").block()).isNotNull();
        assertThat(service.lien(pharmacien(3, 10L), "pharmacie-10-agrement").block()).isNotNull();
        StepVerifier.create(service.lien(patient(6), "pharmacie-10-agrement")).expectError(RessourceMasqueeException.class).verify();
        // Pas de registre de commerce déposé : rien à télécharger.
        StepVerifier.create(service.lien(admin(1), "pharmacie-10-rc")).expectError(IntrouvableException.class).verify();
    }
}
