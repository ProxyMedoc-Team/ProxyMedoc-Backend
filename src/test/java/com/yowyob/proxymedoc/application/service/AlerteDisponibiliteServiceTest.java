package com.yowyob.proxymedoc.application.service;

import static com.yowyob.proxymedoc.domain.model.Fixtures.medicament;
import static com.yowyob.proxymedoc.domain.model.Fixtures.patient;
import static com.yowyob.proxymedoc.domain.model.Fixtures.pharmacie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.reactive.TransactionalOperator;
import com.yowyob.proxymedoc.application.port.in.AlertesUseCase.DemandeAlerte;
import com.yowyob.proxymedoc.application.port.out.AlerteDisponibiliteRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.AlerteDisponibilite;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.evenement.EvenementSortant;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.AlerteDisponibiliteDeclenchee;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.StockRevenu;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

/** NOT-04 : création des alertes et déclenchement unique au retour du stock. */
class AlerteDisponibiliteServiceTest {

    /** Officine de test (fixture) : Yaoundé centre. */
    private static final double LAT = 3.8667;
    private static final double LON = 11.5167;

    private AlerteDisponibiliteRepositoryPort alertes;
    private MedicamentRepositoryPort medicaments;
    private PharmacieRepositoryPort pharmacies;
    private EvenementsPort evenements;
    private AlerteDisponibiliteService service;

    private final Medicament amox = medicament(5, 10L, "Amoxicilline", "500 mg");

    @BeforeEach
    void setUp() {
        alertes = mock(AlerteDisponibiliteRepositoryPort.class);
        medicaments = mock(MedicamentRepositoryPort.class);
        pharmacies = mock(PharmacieRepositoryPort.class);
        evenements = mock(EvenementsPort.class);
        TransactionalOperator transaction = mock(TransactionalOperator.class);
        when(transaction.transactional(any(Mono.class))).thenAnswer(inv -> inv.getArgument(0));
        service = new AlerteDisponibiliteService(alertes, medicaments, pharmacies, evenements, transaction);

        amox.setFormeGalenique("Gélule");
        when(evenements.publier(any())).thenReturn(Mono.empty());
        when(medicaments.findById(5L)).thenReturn(Mono.just(amox));
        when(pharmacies.findById(10L)).thenReturn(Mono.just(pharmacie(10, StatutPharmacie.VALIDEE)));
        when(alertes.clorerExpirees(anyLong(), any(), any())).thenReturn(Mono.empty());
        when(alertes.existeEnAttente(anyLong(), any(), any())).thenReturn(Mono.just(false));
        when(alertes.nombreActives(anyLong(), any())).thenReturn(Mono.just(0L));
        when(alertes.save(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
    }

    private static AlerteDisponibilite alerte(long id, double lat, double lon, double rayon) {
        AlerteDisponibilite a = AlerteDisponibilite.creer(1L, "Amoxicilline", "500 mg", "Gélule", lat, lon, rayon,
                LocalDateTime.now());
        a.setId(id);
        return a;
    }

    private static EvenementSortant revenu() {
        return new EvenementSortant(90L, "StockRevenu", new StockRevenu(10L, 3L, 5L), 0);
    }

    // ------------------------------------------------------------------ Création

    @Test
    void lAlerteDepuisUneFicheReprendLaCleNormaliseeDuProduit() {
        AlerteDisponibilite a = service.creer(patient(1), new DemandeAlerte(5L, null, null, null, LAT, LON, null)).block();
        assertThat(a.getDenomination()).isEqualTo("amoxicilline");
        assertThat(a.getDosage()).isEqualTo("500mg");
        assertThat(a.getRayonKm()).isEqualTo(AlerteDisponibilite.RAYON_PAR_DEFAUT_KM);
        assertThat(a.getExpireLe()).isAfter(LocalDateTime.now().plusDays(29));
    }

    @Test
    void unDoublonEstRefuse() {
        when(alertes.existeEnAttente(anyLong(), any(), any())).thenReturn(Mono.just(true));
        StepVerifier.create(service.creer(patient(1), new DemandeAlerte(null, "Amoxicilline", "500 mg", "Gélule", LAT, LON, 3.0)))
                .expectError(TransitionInterditeException.class)
                .verify();
        verify(alertes, never()).save(any());
    }

    @Test
    void auDelaDeVingtAlertesActivesLaCreationEstRefusee() {
        when(alertes.nombreActives(anyLong(), any())).thenReturn(Mono.just(20L));
        StepVerifier.create(service.creer(patient(1), new DemandeAlerte(null, "Doliprane", null, null, LAT, LON, 3.0)))
                .expectError(TransitionInterditeException.class)
                .verify();
    }

    @Test
    void uneZoneHorsDuCamerounOuUnRayonTropGrandSontRefuses() {
        StepVerifier.create(service.creer(patient(1), new DemandeAlerte(null, "Doliprane", null, null, 48.85, 2.35, 3.0)))
                .expectError(IllegalArgumentException.class).verify();
        StepVerifier.create(service.creer(patient(1), new DemandeAlerte(null, "Doliprane", null, null, LAT, LON, 25.0)))
                .expectError(IllegalArgumentException.class).verify();
    }

    @Test
    void supprimerLAlerteDUnAutreRenvoie404() {
        when(alertes.supprimer(eq(12L), eq(1L), any())).thenReturn(Mono.just(false));
        StepVerifier.create(service.supprimer(patient(1), 12L)).expectError(IntrouvableException.class).verify();
    }

    // ------------------------------------------------------------------ Déclenchement

    @Test
    void seulesLesAlertesDontLaZoneCouvreLOfficineSeDeclenchent() {
        AlerteDisponibilite proche = alerte(12L, LAT + 0.01, LON, 5);      // ~1 km
        AlerteDisponibilite loin = alerte(13L, 4.05, 9.70, 5);            // Douala
        when(alertes.enAttentePour(any(), any())).thenReturn(Flux.just(proche, loin));
        when(alertes.declencher(eq(12L), eq(10L), any())).thenReturn(Mono.just(true));

        service.recevoir(revenu()).block();

        verify(evenements).publier(new AlerteDisponibiliteDeclenchee(12L, 1L, 10L));
        verify(alertes, never()).declencher(eq(13L), anyLong(), any());
    }

    @Test
    void uneAlerteDejaDeclencheeNeNotifiePasUneSecondeFois() {
        when(alertes.enAttentePour(any(), any())).thenReturn(Flux.just(alerte(12L, LAT, LON, 5)));
        when(alertes.declencher(eq(12L), eq(10L), any())).thenReturn(Mono.just(false));

        service.recevoir(revenu()).block();

        verify(evenements, never()).publier(any());
    }

    @Test
    void uneOfficineNonValideeNeDeclencheRien() {
        when(pharmacies.findById(10L)).thenReturn(Mono.just(pharmacie(10, StatutPharmacie.SUSPENDUE)));
        service.recevoir(revenu()).block();
        verify(alertes, never()).enAttentePour(any(), any());
    }

    @Test
    void lesAutresEvenementsSontIgnores() {
        service.recevoir(new EvenementSortant(91L, "AlerteDisponibiliteDeclenchee",
                new AlerteDisponibiliteDeclenchee(12L, 1L, 10L), 0)).block();
        verify(medicaments, never()).findById(anyLong());
    }
}
