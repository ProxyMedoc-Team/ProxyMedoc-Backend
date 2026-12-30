package com.yowyob.proxymedoc.application.service;

import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.evenement.Cible;
import com.yowyob.proxymedoc.domain.model.evenement.Evenement;
import static com.yowyob.proxymedoc.domain.model.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.reactive.TransactionalOperator;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsUseCase.LigneDemandee;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsUseCase.PrescriptionDetaillee;
import com.yowyob.proxymedoc.application.port.out.EngagementRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import com.yowyob.proxymedoc.application.port.out.HabilitationPort;
import com.yowyob.proxymedoc.application.port.out.OrdonnanceRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PartageRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PrescriptionRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.ReferentielPort;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.ConflitVersionException;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.EtatPrescription;
import com.yowyob.proxymedoc.domain.model.EvenementAudit;
import com.yowyob.proxymedoc.domain.model.LignePrescription;
import com.yowyob.proxymedoc.domain.model.Ordonnance;
import com.yowyob.proxymedoc.domain.model.OrigineOrdonnance;
import com.yowyob.proxymedoc.domain.model.ResultatVerification;
import com.yowyob.proxymedoc.domain.model.Partage;
import com.yowyob.proxymedoc.domain.model.Prescription;
import com.yowyob.proxymedoc.domain.model.PrescriptionCloturee;
import com.yowyob.proxymedoc.domain.model.StatutPartage;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.StatutPrescription;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class PrescriptionServiceTest {

    private PrescriptionRepositoryPort prescriptions;
    private OrdonnanceRepositoryPort ordonnancesPapier;
    private PartageRepositoryPort partages;
    private EngagementRepositoryPort engagements;
    private UtilisateurRepositoryPort utilisateurs;
    private PharmacieRepositoryPort pharmacies;
    private ReferentielPort referentiel;
    private HabilitationPort habilitations;
    private EvenementsPort evenements;
    private PrescriptionService service;
    private List<EvenementAudit> audits;

    private final Utilisateur medecin = medecin(7);
    private final Utilisateur patient = patient(1);
    private final Utilisateur officine10 = pharmacien(2, 10L);

    @BeforeEach
    void setUp() {
        prescriptions = mock(PrescriptionRepositoryPort.class);
        ordonnancesPapier = mock(OrdonnanceRepositoryPort.class);
        partages = mock(PartageRepositoryPort.class);
        engagements = mock(EngagementRepositoryPort.class);
        utilisateurs = mock(UtilisateurRepositoryPort.class);
        pharmacies = mock(PharmacieRepositoryPort.class);
        referentiel = mock(ReferentielPort.class);
        habilitations = mock(HabilitationPort.class);
        evenements = mock(EvenementsPort.class);
        TransactionalOperator transaction = mock(TransactionalOperator.class);
        when(transaction.transactional(any(Mono.class))).thenAnswer(inv -> inv.getArgument(0));
        AuditMetierTestSupport.Capture audit = AuditMetierTestSupport.capturer();
        audits = audit.evenements();
        service = new PrescriptionService(prescriptions, ordonnancesPapier, partages, engagements, utilisateurs, pharmacies, referentiel,
                habilitations, evenements, transaction, audit.audit());

        when(prescriptions.findById(any(UUID.class))).thenReturn(Mono.empty());
        when(prescriptions.save(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(prescriptions.findLignes(any(Iterable.class))).thenReturn(Flux.empty());
        when(prescriptions.remplacerLignes(any(), any())).thenAnswer(inv -> Flux.fromIterable(inv.getArgument(1)));
        when(prescriptions.findByOrdonnancePapierId(anyLong())).thenReturn(Mono.empty());
        when(prescriptions.prochainNumero()).thenReturn(Mono.just(77L));
        when(ordonnancesPapier.findById(anyLong())).thenReturn(Mono.empty());
        when(partages.findActifs(any())).thenReturn(Flux.empty());
        when(partages.findActif(any())).thenReturn(Mono.empty());
        when(partages.save(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(utilisateurs.findAllById(any())).thenReturn(Flux.just(medecin, patient));
        when(pharmacies.findAllById(any())).thenReturn(Flux.just(pharmacie(10, StatutPharmacie.VALIDEE)));
        when(pharmacies.findById(anyLong())).thenAnswer(inv -> Mono.just(
                pharmacie(inv.getArgument(0), StatutPharmacie.VALIDEE)));
        when(evenements.publier(any())).thenReturn(Mono.empty());
    }

    // ------------------------------------------------------------------ jeux de données

    private Prescription brouillon() {
        Prescription p = Prescription.creer(medecin, patient, LocalDateTime.now());
        p.setVersion(0L);
        connaitre(p, new ArrayList<>());
        return p;
    }

    private List<LignePrescription> lignesDe(Prescription p, int quantite) {
        LignePrescription l = LignePrescription.creer(p.getId(), 1, produit(5, "Amoxicilline"), "1 cp", null,
                quantite, "boîte");
        l.setId(100L);
        return new ArrayList<>(List.of(l));
    }

    private Prescription emise() {
        Prescription p = Prescription.creer(medecin, patient, LocalDateTime.now());
        List<LignePrescription> lignes = lignesDe(p, 2);
        p.emettre(medecin, true, lignes, 42, null, LocalDateTime.now());
        p.setVersion(3L);
        connaitre(p, lignes);
        return p;
    }

    private void connaitre(Prescription p, List<LignePrescription> lignes) {
        when(prescriptions.findById(p.getId())).thenReturn(Mono.just(p));
        when(prescriptions.findLignes(p.getId())).thenAnswer(inv -> Flux.fromIterable(lignes));
        when(prescriptions.findLignes(any(Iterable.class))).thenAnswer(inv -> Flux.fromIterable(lignes));
    }

    private Partage partageVers(Prescription p, long pharmacieId) {
        Partage partage = Partage.ouvrir(p.getId(), pharmacieId, LocalDateTime.now());
        partage.setId(55L);
        when(partages.findActif(p.getId())).thenReturn(Mono.just(partage));
        when(partages.findActifs(any())).thenReturn(Flux.just(partage));
        return partage;
    }

    // ------------------------------------------------------------------ ORD-01 à ORD-03

    @Test
    void unMedecinCreeUnBrouillonPourUnPatientDesigneParEmail() {
        when(utilisateurs.findByEmail("patient1@test.cm")).thenReturn(Mono.just(patient));

        PrescriptionDetaillee d = service.creer(medecin, null, " Patient1@test.cm ").block();

        assertThat(d.prescription().getStatut()).isEqualTo(StatutPrescription.BROUILLON);
        assertThat(d.prescription().getPatientId()).isEqualTo(1L);
        assertThat(d.medecinNom()).isEqualTo("Dr Paul Medecin7");
    }

    @Test
    void unPharmacienNePeutPasRedigerUneOrdonnance() {
        StepVerifier.create(service.creer(officine10, 1L, null)).expectError(AccesRefuseException.class).verify();
    }

    @Test
    void uneLigneHorsReferentielEstRefusee() {
        Prescription p = brouillon();
        when(referentiel.trouver(999L)).thenReturn(Mono.empty());

        StepVerifier.create(service.remplacerLignes(p.getId(), medecin, 0L,
                        List.of(new com.yowyob.proxymedoc.application.port.in.PrescriptionsUseCase.LigneDemandee(
                                999L, "1 cp", null, 1, "boîte"))))
                .expectErrorMatches(e -> e instanceof IllegalArgumentException && e.getMessage().contains("référentiel"))
                .verify();
    }

    @Test
    void uneVersionPerimeeEstRefuseeAvecUnConflit() {
        Prescription p = brouillon();
        StepVerifier.create(service.emettre(p.getId(), medecin, 99L, null))
                .expectError(ConflitVersionException.class)
                .verify();
    }

    @Test
    void sansHabilitationOnNEmetPasEtOnNeConsommePasDeNumero() {
        Prescription p = brouillon();
        when(prescriptions.findLignes(p.getId())).thenReturn(Flux.fromIterable(lignesDe(p, 1)));
        when(habilitations.estMedecinHabilite(medecin)).thenReturn(Mono.just(false));

        StepVerifier.create(service.emettre(p.getId(), medecin, 0L, null))
                .expectErrorMatches(e -> e instanceof AccesRefuseException && e.getMessage().contains("habilitation"))
                .verify();
        verify(prescriptions, never()).prochainNumero();
    }

    @Test
    void lEmissionPrevientLePatientSansNommerLeMedicament() {
        Prescription p = brouillon();
        when(prescriptions.findLignes(p.getId())).thenReturn(Flux.fromIterable(lignesDe(p, 1)));
        when(habilitations.estMedecinHabilite(medecin)).thenReturn(Mono.just(true));
        when(prescriptions.prochainNumero()).thenReturn(Mono.just(42L));

        PrescriptionDetaillee d = service.emettre(p.getId(), medecin, 0L, null).block();

        assertThat(d.prescription().getCode()).endsWith("-000042");
        verify(evenements).publier(argThat(Notifie.vers(Notifie.compte(1), TypeNotification.ORDONNANCE,
                d.prescription().getCode())));
        verify(evenements, never()).publier(argThat(Notifie.texte("Amoxicilline")));
        assertThat(audits).singleElement().satisfies(audit -> {
            assertThat(audit.action()).isEqualTo("PRESCRIPTION_EMISE");
            assertThat(audit.ancienStatut()).isEqualTo("BROUILLON");
            assertThat(audit.nouveauStatut()).isEqualTo("EMISE");
            assertThat(audit.toString()).doesNotContain("Amoxicilline", "1 cp", "boîte");
        });
    }

    @Test
    void uneOfficineSansPartageActifNeVoitPasLOrdonnance() {
        Prescription p = emise();
        partageVers(p, 10L);

        assertThat(service.obtenir(p.getId(), officine10).block().lignes().get(0).reliquat()).isEqualTo(2);
        StepVerifier.create(service.obtenir(p.getId(), pharmacien(3, 99L))).expectError(IntrouvableException.class).verify();
        StepVerifier.create(service.obtenir(p.getId(), admin(9))).expectError(IntrouvableException.class).verify();
        StepVerifier.create(service.obtenir(p.getId(), patient(2))).expectError(IntrouvableException.class).verify();
    }

    @Test
    void lePatientNeVoitPasLesBrouillonsEtLaListeEstPaginee() {
        Prescription b = brouillon();
        Prescription e1 = emise();
        Prescription e2 = emise();
        when(prescriptions.findByPatientId(1L)).thenReturn(Flux.just(b, e1, e2));

        Page<PrescriptionDetaillee> page = service.lister(patient, null, null, Pagination.de(0, 1)).block();

        assertThat(page.total()).isEqualTo(2);
        assertThat(page.contenu()).hasSize(1);
        assertThat(page.contenu().get(0).etat()).isEqualTo(EtatPrescription.EMISE);
    }

    @Test
    void lAdministrateurNeListeAucuneOrdonnance() {
        assertThat(service.lister(admin(9), null, null, Pagination.de(null, null)).block().total()).isZero();
    }

    // ------------------------------------------------------------------ ORD-04 et ORD-06

    @Test
    void lAnnulationTermineLePartageEtPublieLEvenementPourLeBlocReservation() {
        Prescription p = emise();
        Partage partage = partageVers(p, 10L);

        service.annuler(p.getId(), medecin, 3L, "Erreur de dosage").block();

        assertThat(partage.getStatut()).isEqualTo(StatutPartage.TERMINE);
        ArgumentCaptor<Evenement> evenement = ArgumentCaptor.forClass(Evenement.class);
        verify(evenements).publier(evenement.capture());
        assertThat(evenement.getValue()).isEqualTo(new PrescriptionCloturee(p.getId(), StatutPrescription.ANNULEE, 10L,
                p.getCode(), p.getPatientId()));
        verify(evenements).publier(argThat(Notifie.vers(Notifie.officine(10), TypeNotification.ORDONNANCE, "annulée")));
    }

    @Test
    void unConflitNAnnulePasLesAutresExpirations() {
        Prescription enConflit = emise();
        enConflit.setDateExpiration(LocalDate.now().minusDays(1));
        Prescription ok = emise();
        ok.setDateExpiration(LocalDate.now().minusDays(1));
        when(prescriptions.findEmisesExpireesAvant(any())).thenReturn(Flux.just(enConflit, ok));
        when(prescriptions.save(enConflit)).thenReturn(Mono.error(new OptimisticLockingFailureException("conflit")));

        assertThat(service.expirerEchues().block()).isEqualTo(1L);
        assertThat(ok.getStatut()).isEqualTo(StatutPrescription.EXPIREE);
        verify(evenements).publier(new PrescriptionCloturee(ok.getId(), StatutPrescription.EXPIREE, null, ok.getCode(),
                ok.getPatientId()));
    }

    // ------------------------------------------------------------------ PAR-01 à PAR-03

    @Test
    void unSeulPartageActifALaFois() {
        Prescription p = emise();
        partageVers(p, 10L);

        StepVerifier.create(service.partager(p.getId(), patient, 11L))
                .expectErrorMatches(e -> e instanceof TransitionInterditeException && e.getMessage().contains("transfert"))
                .verify();
    }

    @Test
    void leTransfertEstRefuseTantQuUneReservationBloqueDesQuantites() {
        Prescription p = emise();
        Partage actif = partageVers(p, 10L);
        when(engagements.aDesEngagements(p.getId(), 10L)).thenReturn(Mono.just(true));

        StepVerifier.create(service.transfererPartage(p.getId(), patient, 11L))
                .expectError(TransitionInterditeException.class)
                .verify();
        assertThat(actif.estActif()).isTrue();
    }

    @Test
    void leTransfertRevoqueLAncienPartageEtOuvreLeNouveau() {
        Prescription p = emise();
        Partage actif = partageVers(p, 10L);
        when(engagements.aDesEngagements(p.getId(), 10L)).thenReturn(Mono.just(false));

        service.transfererPartage(p.getId(), patient, 11L).block();

        assertThat(actif.getStatut()).isEqualTo(StatutPartage.REVOQUE);
        verify(partages).save(argThat(partage -> partage.estActif() && partage.getPharmacieId() == 11L));
        verify(evenements).publier(argThat(Notifie.vers(Notifie.officine(11), TypeNotification.ORDONNANCE, "transmise")));
    }

    @Test
    void seulLePatientTransmetSonOrdonnance() {
        Prescription p = emise();
        StepVerifier.create(service.partager(p.getId(), patient(2), 10L)).expectError(IntrouvableException.class).verify();
    }

    // ------------------------------------------------------------------ ORD-07 : interface du bloc 4

    @Test
    void onNEngageQueChezLOfficineDestinataire() {
        Prescription p = emise();
        partageVers(p, 10L);

        StepVerifier.create(service.engager(p.getId(), 100L, 11L, 1))
                .expectErrorMatches(e -> e instanceof TransitionInterditeException && e.getMessage().contains("transmise"))
                .verify();
        verify(engagements, never()).engager(anyLong(), anyLong(), anyInt());
    }

    @Test
    void onNEngagePasAuDelaDuReliquat() {
        Prescription p = emise();
        partageVers(p, 10L);
        when(engagements.engager(100L, 10L, 3)).thenReturn(Mono.just(false));

        StepVerifier.create(service.engager(p.getId(), 100L, 10L, 3))
                .expectErrorMatches(e -> e.getMessage().contains("reliquat"))
                .verify();
    }

    @Test
    void laDelivranceTotaleFermeLAccesDeLOfficineEtPrevientLeMedecin() {
        Prescription p = emise();
        LignePrescription l = prescriptions.findLignes(p.getId()).blockFirst();
        Partage partage = partageVers(p, 10L);
        when(engagements.delivrer(100L, 10L, 2)).thenAnswer(inv -> {
            l.setQuantiteDelivree(2);
            return Mono.just(true);
        });

        service.delivrer(p.getId(), 100L, 10L, 2).block();

        assertThat(partage.getStatut()).isEqualTo(StatutPartage.TERMINE);
        verify(evenements).publier(argThat(Notifie.vers(Notifie.compte(7), TypeNotification.ORDONNANCE, "entièrement délivrée")));
    }

    @Test
    void uneLigneDUneAutreOrdonnanceEstIntrouvable() {
        Prescription p = emise();
        partageVers(p, 10L);
        StepVerifier.create(service.engager(p.getId(), 999L, 10L, 1)).expectError(IntrouvableException.class).verify();
        StepVerifier.create(service.engager(UUID.randomUUID(), 100L, 10L, 1)).expectError(IntrouvableException.class).verify();
    }

    // ------------------------------------------------------------------ ORD-05 : correction

    @Test
    void laCorrectionRemplaceLAncienneEtRecopieSesLignesDansUnNouveauBrouillon() {
        Prescription p = emise();
        Partage partage = partageVers(p, 10L);

        PrescriptionDetaillee d = service.remplacer(p.getId(), medecin, 3L).block();

        Prescription nouvelle = d.prescription();
        assertThat(nouvelle.getStatut()).isEqualTo(StatutPrescription.BROUILLON);
        assertThat(nouvelle.getRemplaceId()).isEqualTo(p.getId());
        assertThat(p.getStatut()).isEqualTo(StatutPrescription.REMPLACEE);
        assertThat(p.getRemplaceeParId()).isEqualTo(nouvelle.getId());
        assertThat(partage.getStatut()).isEqualTo(StatutPartage.TERMINE);

        ArgumentCaptor<List<LignePrescription>> copies = ArgumentCaptor.forClass(List.class);
        verify(prescriptions).remplacerLignes(eq(nouvelle.getId()), copies.capture());
        assertThat(copies.getValue()).singleElement().satisfies(l -> {
            assertThat(l.getPrescriptionId()).isEqualTo(nouvelle.getId());
            assertThat(l.getDenomination()).isEqualTo("Amoxicilline");
            assertThat(l.prescrite()).isEqualTo(2);
            assertThat(l.engagee() + l.delivree()).isZero();
        });
        // La nouvelle version est enregistrée avant l'ancienne (clés étrangères croisées).
        var ordre = org.mockito.Mockito.inOrder(prescriptions);
        ordre.verify(prescriptions).save(argThat(x -> x.getId().equals(nouvelle.getId())));
        ordre.verify(prescriptions).save(argThat(x -> x.getId().equals(p.getId())));
        verify(evenements).publier(new PrescriptionCloturee(p.getId(), StatutPrescription.REMPLACEE, 10L, p.getCode(),
                p.getPatientId()));
    }

    @Test
    void laCorrectionEstRefuseeApresUneDelivranceOuSurUneVersionPerimee() {
        Prescription p = emise();
        StepVerifier.create(service.remplacer(p.getId(), medecin, 1L)).expectError(ConflitVersionException.class).verify();

        prescriptions.findLignes(p.getId()).blockFirst().setQuantiteDelivree(1);
        StepVerifier.create(service.remplacer(p.getId(), medecin, 3L))
                .expectErrorMatches(e -> e instanceof TransitionInterditeException && e.getMessage().contains("délivrée"))
                .verify();
        verify(evenements, never()).publier(any());
    }

    @Test
    void unAutreMedecinNeVoitPasLOrdonnanceACorriger() {
        Prescription p = emise();
        StepVerifier.create(service.remplacer(p.getId(), medecin(8), null)).expectError(IntrouvableException.class).verify();
    }

    // ------------------------------------------------------------------ PAP-03 : transcription

    private Ordonnance papier(ResultatVerification resultat) {
        Ordonnance o = Ordonnance.envoyer(1L, 10L, "/uploads/x.pdf", "abc", false);
        o.setId(8L);
        if (resultat != null) {
            o.verifier(officine10, resultat, resultat == ResultatVerification.NON_CONFORME ? "illisible" : null,
                    LocalDateTime.now());
        }
        when(ordonnancesPapier.findById(8L)).thenReturn(Mono.just(o));
        return o;
    }

    private final List<LigneDemandee> uneLigne = List.of(new LigneDemandee(5L, "1 cp matin et soir", "7 jours", 2, "boîte"));

    @Test
    void laTranscriptionCreeUneOrdonnanceNumeriseeDejaTransmiseALOfficine() {
        papier(ResultatVerification.CONFORME);
        when(referentiel.trouver(5L)).thenReturn(Mono.just(produit(5, "Amoxicilline")));

        PrescriptionDetaillee d = service.transcrire(8L, officine10, uneLigne).block();

        Prescription p = d.prescription();
        assertThat(p.getOrigine()).isEqualTo(OrigineOrdonnance.NUMERISEE);
        assertThat(p.getStatut()).isEqualTo(StatutPrescription.EMISE);
        assertThat(p.getCode()).matches("NUM-\\d{4}-000077");
        assertThat(p.getMedecinId()).isNull();
        assertThat(p.getEmpreinte()).isNull();
        assertThat(p.getPatientId()).isEqualTo(1L);
        assertThat(p.getOrdonnancePapierId()).isEqualTo(8L);
        assertThat(p.mention()).isEqualTo(Prescription.MENTION_NUMERISEE);
        verify(partages).save(argThat(x -> x.getPharmacieId().equals(10L) && x.getPrescriptionId().equals(p.getId())
                && x.getStatut() == StatutPartage.ACTIF));
        verify(evenements).publier(argThat(Notifie.vers(Notifie.compte(1), TypeNotification.ORDONNANCE, "transcrite")));
        verify(evenements, never()).publier(argThat(Notifie.texte("Amoxicilline")));
    }

    @Test
    void laTranscriptionExigeUneVerificationConformeEtNeSeFaitQuUneFois() {
        papier(null);
        StepVerifier.create(service.transcrire(8L, officine10, uneLigne))
                .expectErrorMatches(e -> e instanceof TransitionInterditeException && e.getMessage().contains("conforme"))
                .verify();

        papier(ResultatVerification.NON_CONFORME);
        StepVerifier.create(service.transcrire(8L, officine10, uneLigne)).expectError(TransitionInterditeException.class).verify();

        papier(ResultatVerification.CONFORME);
        when(prescriptions.findByOrdonnancePapierId(8L)).thenReturn(Mono.just(new Prescription()));
        StepVerifier.create(service.transcrire(8L, officine10, uneLigne))
                .expectErrorMatches(e -> e.getMessage().contains("déjà été transcrite"))
                .verify();
        verify(prescriptions, never()).prochainNumero();
    }

    @Test
    void uneAutreOfficineNeVoitPasLOrdonnancePapier() {
        papier(ResultatVerification.CONFORME);
        StepVerifier.create(service.transcrire(8L, pharmacien(3, 11L), uneLigne)).expectError(IntrouvableException.class).verify();
        StepVerifier.create(service.transcrire(8L, patient, uneLigne)).expectError(AccesRefuseException.class).verify();
    }

    @Test
    void laDelivranceTotaleDUneOrdonnanceNumeriseeNePrevientAucunMedecin() {
        Ordonnance o = papier(ResultatVerification.CONFORME);
        Prescription p = Prescription.transcrire(o, officine10, 1, LocalDateTime.now());
        List<LignePrescription> lignes = lignesDe(p, 2);
        connaitre(p, lignes);
        Partage partage = partageVers(p, 10L);
        when(engagements.delivrer(100L, 10L, 2)).thenAnswer(inv -> {
            lignes.get(0).setQuantiteDelivree(2);
            return Mono.just(true);
        });

        service.delivrer(p.getId(), 100L, 10L, 2).block();

        assertThat(partage.getStatut()).isEqualTo(StatutPartage.TERMINE);
        verify(evenements, never()).publier(argThat(Notifie.versGenre(Cible.Compte.class)));
    }
}
