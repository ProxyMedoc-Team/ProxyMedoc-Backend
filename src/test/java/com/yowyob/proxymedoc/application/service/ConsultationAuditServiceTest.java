package com.yowyob.proxymedoc.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.application.port.out.CriteresAudit;
import com.yowyob.proxymedoc.application.port.out.JournalAuditPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.model.Fixtures;
import reactor.core.publisher.Mono;

class ConsultationAuditServiceTest {

    private JournalAuditPort journal;
    private ConsultationAuditService service;

    @BeforeEach
    void setUp() {
        journal = mock(JournalAuditPort.class);
        when(journal.consulter(any(), any())).thenReturn(Mono.just(new Page<>(List.of(), 0, 20, 0)));
        service = new ConsultationAuditService(journal);
    }

    @Test
    void patientNePeutFiltrerQueSesPropresActionsEtAppliqueFiltresEtPagination() {
        Utilisateur patient = Fixtures.patient(12);
        Instant du = Instant.parse("2026-01-01T00:00:00Z");
        Instant au = Instant.parse("2026-01-31T23:59:59Z");

        service.consulter(patient, "12", "48", du, au, new Pagination(2, 10)).block();

        verify(journal).consulter(new CriteresAudit("12", "48", du, au, null, null), new Pagination(2, 10));
        var resultatVide = service.consulter(patient, "99", null, null, null, new Pagination(0, 20)).block();
        assertThat(resultatVide.total()).isZero();
        verify(journal, never()).consulter(new CriteresAudit("99", null, null, null, null, null),
                new Pagination(0, 20));
    }

    @Test
    void officineResteBorneAsonContexteMemeAvecFiltreActeur() {
        Utilisateur pharmacien = Fixtures.pharmacien(3, 10L);

        service.consulter(pharmacien, "12", "48", null, null, new Pagination(1, 5)).block();

        verify(journal).consulter(new CriteresAudit("12", "48", null, null, "OFFICINE", "10"),
                new Pagination(1, 5));
    }

    @Test
    void medecinEtPeriodeInverseeSontRefuses() {
        assertThatThrownBy(() -> service.consulter(Fixtures.medecin(4), null, null, null, null,
                new Pagination(0, 20))).isInstanceOf(AccesRefuseException.class);
        assertThatThrownBy(() -> service.consulter(Fixtures.patient(12), null, null,
                Instant.parse("2026-02-01T00:00:00Z"), Instant.parse("2026-01-01T00:00:00Z"),
                new Pagination(0, 20))).isInstanceOf(IllegalArgumentException.class);
    }
}
