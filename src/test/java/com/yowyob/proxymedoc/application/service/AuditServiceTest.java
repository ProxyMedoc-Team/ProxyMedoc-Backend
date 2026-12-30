package com.yowyob.proxymedoc.application.service;

import static com.yowyob.proxymedoc.domain.model.Fixtures.admin;
import static com.yowyob.proxymedoc.domain.model.Fixtures.patient;
import static com.yowyob.proxymedoc.domain.model.Fixtures.pharmacien;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.application.port.out.JournalAuditLecturePort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.model.EmpreinteAudit;
import com.yowyob.proxymedoc.domain.model.EntreeJournalAudit;
import com.yowyob.proxymedoc.domain.model.EvenementAudit;
import com.yowyob.proxymedoc.domain.model.FiltreAudit;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.VerificationAudit;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class AuditServiceTest {

    private JournalAuditLecturePort journal;
    private AuditService service;

    @BeforeEach
    void setUp() {
        journal = mock(JournalAuditLecturePort.class);
        when(journal.rechercher(any(), any())).thenReturn(Mono.just(new Page<>(List.of(), 0, 20, 0)));
        service = new AuditService(journal);
    }

    private FiltreAudit filtreTransmis() {
        ArgumentCaptor<FiltreAudit> filtre = ArgumentCaptor.forClass(FiltreAudit.class);
        verify(journal).rechercher(filtre.capture(), any());
        return filtre.getValue();
    }

    @Test
    void lAdminVoitToutEtPeutFiltrer() {
        service.historique(admin(1), "12", "reservation:42", LocalDate.parse("2026-12-01"),
                LocalDate.parse("2026-12-31"), Pagination.de(0, 20)).block();
        FiltreAudit f = filtreTransmis();
        assertThat(f.acteurId()).isEqualTo("12");
        assertThat(f.objetType()).isEqualTo("RESERVATION");
        assertThat(f.objetId()).isEqualTo("42");
        assertThat(f.contexteId()).isNull();
        assertThat(f.du()).isEqualTo(Instant.parse("2026-12-01T00:00:00Z"));
        assertThat(f.au()).isEqualTo(Instant.parse("2027-01-01T00:00:00Z"));
    }

    @Test
    void unPatientNeVoitQueSesActions() {
        service.historique(patient(5), null, null, null, null, Pagination.de(0, 20)).block();
        assertThat(filtreTransmis().acteurId()).isEqualTo("5");
    }

    @Test
    void demanderLesActionsDUnAutreNeRenvoieRien() {
        Page<EntreeJournalAudit> page = service.historique(patient(5), "6", null, null, null, Pagination.de(0, 20)).block();
        assertThat(page.total()).isZero();
        verify(journal, never()).rechercher(any(), any());
    }

    @Test
    void leTitulaireVoitLesEvenementsDeSonOfficine() {
        service.historique(pharmacien(3, 10L), null, null, null, null, Pagination.de(0, 20)).block();
        FiltreAudit f = filtreTransmis();
        assertThat(f.contexteType()).isEqualTo("OFFICINE");
        assertThat(f.contexteId()).isEqualTo("10");
        assertThat(f.acteurId()).isNull();
    }

    @Test
    void unFiltreInvalideEstRefuse() {
        StepVerifier.create(service.historique(admin(1), "toto@example.cm", null, null, null, Pagination.de(0, 20)))
                .expectError(IllegalArgumentException.class).verify();
        StepVerifier.create(service.historique(admin(1), null, "reservation;drop", null, null, Pagination.de(0, 20)))
                .expectError(IllegalArgumentException.class).verify();
        StepVerifier.create(service.historique(admin(1), null, null, LocalDate.parse("2026-12-31"),
                        LocalDate.parse("2026-12-01"), Pagination.de(0, 20)))
                .expectError(IllegalArgumentException.class).verify();
    }

    @Test
    void laVerificationEstReserveeALAdminEtControleLaTete() {
        StepVerifier.create(service.verifier(patient(5))).expectError(AccesRefuseException.class).verify();

        EvenementAudit e = new EvenementAudit(UUID.randomUUID(), "1", "PATIENT", null, null, "RESERVATION", "1",
                "RESERVATION_CREEE", null, null, Instant.now(), UUID.randomUUID().toString());
        String empreinte = EmpreinteAudit.calculer(e, VerificationAudit.ORIGINE);
        when(journal.chaine()).thenReturn(Flux.just(new EntreeJournalAudit(1, e, VerificationAudit.ORIGINE, empreinte)));
        when(journal.tete()).thenReturn(Mono.just(empreinte));
        VerificationAudit v = service.verifier(admin(1)).block();
        assertThat(v.valide()).isTrue();
        assertThat(v.lignesVerifiees()).isEqualTo(1);

        when(journal.tete()).thenReturn(Mono.just("f".repeat(64)));
        assertThat(service.verifier(admin(1)).block().premiereRupture().raison()).isEqualTo("TETE_INCOHERENTE");
    }

    @Test
    void lePerimetreDeLAdminNeContraintRien() {
        FiltreAudit p = AuditService.perimetre(admin(1));
        assertThat(p).isEqualTo(new FiltreAudit(null, null, null, null, null, null, null));
        verify(journal, never()).rechercher(eq(p), any());
    }
}
