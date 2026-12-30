package com.yowyob.proxymedoc.application.service;

import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import static com.yowyob.proxymedoc.domain.model.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.reactive.TransactionalOperator;
import com.yowyob.proxymedoc.application.port.in.OrdonnancesUseCase.OrdonnanceDetaillee;
import com.yowyob.proxymedoc.application.port.out.OrdonnanceRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PrescriptionRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockageFichiersPort;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.model.FichierEnvoye;
import com.yowyob.proxymedoc.domain.model.EvenementAudit;
import com.yowyob.proxymedoc.domain.model.Ordonnance;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.TypeFichier;
import com.yowyob.proxymedoc.domain.service.Empreinte;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.Prescription;
import com.yowyob.proxymedoc.domain.model.ResultatVerification;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class OrdonnanceServiceTest {

    private static final byte[] PDF = {'%', 'P', 'D', 'F', '-', '1', '.', '4'};

    private OrdonnanceRepositoryPort ordonnances;
    private StockageFichiersPort fichiers;
    private PrescriptionRepositoryPort transcriptions;
    private OrdonnanceService service;
    private java.util.List<EvenementAudit> audits;

    @BeforeEach
    void setUp() {
        ordonnances = mock(OrdonnanceRepositoryPort.class);
        PharmacieRepositoryPort pharmacies = mock(PharmacieRepositoryPort.class);
        fichiers = mock(StockageFichiersPort.class);
        EvenementsPort evenements = mock(EvenementsPort.class);
        when(evenements.publier(any())).thenReturn(Mono.empty());
        transcriptions = mock(PrescriptionRepositoryPort.class);
        AuditMetierTestSupport.Capture audit = AuditMetierTestSupport.capturer();
        audits = audit.evenements();
        service = new OrdonnanceService(ordonnances, pharmacies, mock(UtilisateurRepositoryPort.class), fichiers, evenements,
                transcriptions, transactionSansTransaction(), audit.audit());
        when(transcriptions.findByOrdonnancePapierId(anyLong())).thenReturn(Mono.empty());
        when(transcriptions.findByOrdonnancePapierIds(any())).thenReturn(Flux.empty());

        when(pharmacies.findById(10L)).thenReturn(Mono.just(pharmacie(10, StatutPharmacie.VALIDEE)));
        when(fichiers.stocker(any(), any(), any(), any())).thenReturn(Mono.just("/uploads/ordonnances/fichiers/x.pdf"));
        when(ordonnances.save(any())).thenAnswer(inv -> {
            Ordonnance o = inv.getArgument(0);
            o.setId(8L);
            return Mono.just(o);
        });
    }

    private static TransactionalOperator transactionSansTransaction() {
        var transaction = mock(TransactionalOperator.class);
        when(transaction.transactional(any(Mono.class))).thenAnswer(inv -> inv.getArgument(0));
        return transaction;
    }

    @Test
    void leDepotCalculeLEmpreinteEtUtiliseLesReglesDesOrdonnances() {
        when(ordonnances.existsByEmpreinte(any())).thenReturn(Mono.just(false));

        OrdonnanceDetaillee d = service.envoyer(patient(1), 10L, new FichierEnvoye("o.pdf", PDF)).block();

        assertThat(d.ordonnance().getEmpreinte()).isEqualTo(Empreinte.sha256(PDF));
        assertThat(d.ordonnance().estDoublonSuspect()).isFalse();
        verify(fichiers).stocker(any(), eq("ordonnances"), eq("fichiers"), eq(TypeFichier.ORDONNANCE));
        assertThat(audits).singleElement().satisfies(audit -> {
            assertThat(audit.action()).isEqualTo("ORDONNANCE_PAPIER_DEPOSEE");
            assertThat(audit.nouveauStatut()).isEqualTo("EN_ATTENTE");
            assertThat(audit.toString()).doesNotContain("o.pdf", Empreinte.sha256(PDF), "/uploads/ordonnances");
        });
    }

    @Test
    void unFichierDejaDeposeEstSignaleCommeDoublon() {
        when(ordonnances.existsByEmpreinte(Empreinte.sha256(PDF))).thenReturn(Mono.just(true));

        OrdonnanceDetaillee d = service.envoyer(patient(1), 10L, new FichierEnvoye("o.pdf", PDF)).block();

        assertThat(d.ordonnance().estDoublonSuspect()).isTrue();
    }

    @Test
    void uneOrdonnanceTranscriteNePeutPlusEtreReverifiee() {
        Ordonnance o = Ordonnance.envoyer(1L, 10L, "/uploads/x.pdf", "abc", false);
        o.setId(8L);
        when(ordonnances.findById(8L)).thenReturn(Mono.just(o));
        when(transcriptions.findByOrdonnancePapierId(8L)).thenReturn(Mono.just(new Prescription()));

        StepVerifier.create(service.verifier(8L, pharmacien(2, 10L), ResultatVerification.NON_CONFORME, "faux"))
                .expectError(TransitionInterditeException.class)
                .verify();
        assertThat(o.getResultatVerification()).isNull();
    }
}
