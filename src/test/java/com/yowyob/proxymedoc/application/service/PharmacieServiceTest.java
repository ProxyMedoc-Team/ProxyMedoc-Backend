package com.yowyob.proxymedoc.application.service;

import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import com.yowyob.proxymedoc.application.port.out.JournalAuditPort;
import com.yowyob.proxymedoc.domain.model.evenement.Cible;
import static org.mockito.ArgumentMatchers.argThat;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.DecisionAgrement;
import static org.mockito.ArgumentMatchers.isNull;
import static com.yowyob.proxymedoc.domain.model.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.application.port.out.CartographiePort;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockageFichiersPort;
import com.yowyob.proxymedoc.domain.model.InfosPharmacie;
import com.yowyob.proxymedoc.domain.model.EvenementAudit;
import com.yowyob.proxymedoc.domain.model.EvenementAuditEnregistre;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import org.mockito.ArgumentCaptor;

class PharmacieServiceTest {

    private PharmacieRepositoryPort pharmacies;
    private CartographiePort cartographie;
    private EvenementsPort evenements;
    private PharmacieService service;
    private UtilisateurRepositoryPort utilisateurs;
    private JournalAuditPort journalAudit;
    private Pharmacie pharmacie;
    private final Utilisateur pharmacien = pharmacien(2, 10L);

    @BeforeEach
    void setUp() {
        pharmacies = mock(PharmacieRepositoryPort.class);
        cartographie = mock(CartographiePort.class);
        evenements = mock(EvenementsPort.class);
        when(evenements.publier(any())).thenReturn(Mono.empty());
        journalAudit = mock(JournalAuditPort.class);
        when(journalAudit.enregistrer(any())).thenAnswer(inv -> Mono.just(new EvenementAuditEnregistre(
                inv.getArgument(0), "0".repeat(64), "0".repeat(64))));
        utilisateurs = mock(UtilisateurRepositoryPort.class);
        service = new PharmacieService(pharmacies, mock(StockRepositoryPort.class), mock(MedicamentRepositoryPort.class),
                mock(StockageFichiersPort.class), cartographie, evenements, utilisateurs, new AuditMetier(journalAudit));
        when(utilisateurs.save(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        pharmacie = pharmacie(10, StatutPharmacie.VALIDEE);
        when(pharmacies.findById(10L)).thenReturn(Mono.just(pharmacie));
        when(pharmacies.save(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
    }

    private static InfosPharmacie nom(String nom) {
        return new InfosPharmacie(nom, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    @Test
    void renommerUnePharmacieValideePrevientLesAdmins() {
        service.majInfos(pharmacien, nom("Pharmacie du Lac")).block();
        verify(evenements).publier(argThat(Notifie.vers(Notifie.admins(), TypeNotification.COMPTE, "désormais « Pharmacie du Lac »")));
    }

    @Test
    void changerLAdresseNePrevientPasLesAdmins() {
        service.majInfos(pharmacien, new InfosPharmacie(null, "5 rue X", null, null, null, null, null, null, null, null,
                null, null, null)).block();
        verify(evenements, never()).publier(argThat(Notifie.versGenre(Cible.Admins.class)));
    }

    @Test
    void unPatientNaPasDePharmacie() {
        StepVerifier.create(service.majInfos(patient(1), nom("X"))).expectErrorMatches(e -> e.getMessage().contains("Aucune pharmacie")).verify();
    }

    /** Simule la mise à jour conditionnelle : n'agit que si le statut attendu est encore en place. */
    private void baseDeDonneesApplique() {
        when(pharmacies.changerStatut(eq(10L), any(), any(), any(), any(), any())).thenAnswer(inv -> {
            if (pharmacie.getStatut() != inv.getArgument(1)) {
                return Mono.just(false);
            }
            pharmacie.setStatut(inv.getArgument(2));
            pharmacie.setMotifStatut(inv.getArgument(3));
            return Mono.just(true);
        });
    }

    @Test
    void lAdminValideEtLaPharmacieEstPrevenue() {
        pharmacie.setStatut(StatutPharmacie.EN_ATTENTE);
        baseDeDonneesApplique();
        assertThat(service.deciderAgrement(admin(3), 10L, DecisionAgrement.VALIDER, null).block().getStatut())
                .isEqualTo(StatutPharmacie.VALIDEE);
        verify(evenements).publier(argThat(Notifie.vers(Notifie.officine(10), TypeNotification.COMPTE, "a été validée")));
        ArgumentCaptor<EvenementAudit> evenement = ArgumentCaptor.forClass(EvenementAudit.class);
        verify(journalAudit).enregistrer(evenement.capture());
        assertThat(evenement.getValue().acteurId()).isEqualTo("3");
        assertThat(evenement.getValue().objetType()).isEqualTo("PHARMACIE");
        assertThat(evenement.getValue().objetId()).isEqualTo("10");
        assertThat(evenement.getValue().action()).isEqualTo("AGREMENT_DECIDE");
        assertThat(evenement.getValue().ancienStatut()).isEqualTo("EN_ATTENTE");
        assertThat(evenement.getValue().nouveauStatut()).isEqualTo("VALIDEE");
        assertThat(evenement.getValue().toString()).doesNotContain("nom", "motif", "licence");
        verify(pharmacies).changerStatut(eq(10L), eq(StatutPharmacie.EN_ATTENTE), eq(StatutPharmacie.VALIDEE), isNull(),
                eq(3L), any());
    }

    @Test
    void uneErreurDuJournalFaitEchouerLaDecision() {
        pharmacie.setStatut(StatutPharmacie.EN_ATTENTE);
        baseDeDonneesApplique();
        when(journalAudit.enregistrer(any())).thenReturn(Mono.error(new IllegalStateException("journal indisponible")));

        StepVerifier.create(service.deciderAgrement(admin(3), 10L, DecisionAgrement.VALIDER, null))
                .expectErrorMessage("journal indisponible")
                .verify();
    }

    @Test
    void rejeterOuSuspendreExigeUnMotif() {
        pharmacie.setStatut(StatutPharmacie.EN_ATTENTE);
        StepVerifier.create(service.deciderAgrement(admin(3), 10L, DecisionAgrement.REJETER, "  "))
                .expectErrorMatches(e -> e instanceof IllegalArgumentException && e.getMessage().contains("motif"))
                .verify();
        verify(pharmacies, never()).changerStatut(any(), any(), any(), any(), any(), any());
    }

    @Test
    void laSuspensionTransmetLeMotifAuTitulaire() {
        baseDeDonneesApplique();
        Pharmacie p = service.deciderAgrement(admin(3), 10L, DecisionAgrement.SUSPENDRE, " Agrément expiré ").block();
        assertThat(p.getStatut()).isEqualTo(StatutPharmacie.SUSPENDUE);
        assertThat(p.getMotifStatut()).isEqualTo("Agrément expiré");
        verify(evenements).publier(argThat(Notifie.vers(Notifie.officine(10), TypeNotification.COMPTE, "Motif : Agrément expiré")));
    }

    @Test
    void onNeSuspendPasUneOfficineEnAttente() {
        pharmacie.setStatut(StatutPharmacie.EN_ATTENTE);
        StepVerifier.create(service.deciderAgrement(admin(3), 10L, DecisionAgrement.SUSPENDRE, "x"))
                .expectError(TransitionInterditeException.class).verify();
    }

    @Test
    void uneOfficineRejeteeNeSeValidePlus() {
        pharmacie.setStatut(StatutPharmacie.REJETEE);
        StepVerifier.create(service.deciderAgrement(admin(3), 10L, DecisionAgrement.VALIDER, null))
                .expectError(TransitionInterditeException.class).verify();
    }

    @Test
    void deuxAdminsSimultanesUnSeulGagne() {
        pharmacie.setStatut(StatutPharmacie.EN_ATTENTE);
        // Entre la lecture et l'écriture, un autre admin a déjà rejeté : la mise à jour ne touche aucune ligne.
        when(pharmacies.changerStatut(eq(10L), any(), any(), any(), any(), any())).thenReturn(Mono.just(false));
        StepVerifier.create(service.deciderAgrement(admin(3), 10L, DecisionAgrement.VALIDER, null))
                .expectErrorMatches(e -> e instanceof TransitionInterditeException && e.getMessage().contains("autre administrateur"))
                .verify();
        verify(evenements, never()).publier(argThat(Notifie.versGenre(Cible.Officine.class)));
    }

    @Test
    void lAncienneRouteRouvreUneOfficineSuspendueSansMotif() {
        pharmacie.setStatut(StatutPharmacie.SUSPENDUE);
        baseDeDonneesApplique();
        assertThat(service.changerStatut(admin(3), 10L, "validee", null).block().getStatut()).isEqualTo(StatutPharmacie.VALIDEE);
        verify(evenements).publier(argThat(Notifie.vers(Notifie.officine(10), TypeNotification.COMPTE, "rouverte")));
    }

    @Test
    void lAncienneRouteSuspendSansMotif() {
        baseDeDonneesApplique();
        assertThat(service.changerStatut(admin(3), 10L, "SUSPENDUE", null).block().getStatut())
                .isEqualTo(StatutPharmacie.SUSPENDUE);
    }

    @Test
    void aLaValidationLeDemandeurDevientTitulaire() {
        pharmacie.setStatut(StatutPharmacie.EN_ATTENTE);
        pharmacie.setDemandeurId(1L);
        Utilisateur demandeur = patient(1);
        when(utilisateurs.findById(1L)).thenReturn(Mono.just(demandeur));
        baseDeDonneesApplique();
        service.deciderAgrement(admin(3), 10L, DecisionAgrement.VALIDER, null).block();
        assertThat(demandeur.getRole()).isEqualTo(Role.PHARMACIE);
        assertThat(demandeur.getPharmacieId()).isEqualTo(10L);
        // Désormais rattaché : prévenu avec le personnel ; le doublon (demandeur + officine) est
        // éliminé à l'envoi par le bloc 5 (NotificationServiceTest).
        verify(evenements).publier(argThat(Notifie.vers(Notifie.officine(10), TypeNotification.COMPTE, "a été validée")));
    }

    @Test
    void leDemandeurRejeteEstPrevenuDirectementEtResteDansSonRole() {
        pharmacie.setStatut(StatutPharmacie.EN_ATTENTE);
        pharmacie.setDemandeurId(1L);
        Utilisateur demandeur = patient(1);
        when(utilisateurs.findById(1L)).thenReturn(Mono.just(demandeur));
        baseDeDonneesApplique();
        service.deciderAgrement(admin(3), 10L, DecisionAgrement.REJETER, "RCCM illisible").block();
        assertThat(demandeur.getRole()).isEqualTo(Role.PATIENT);
        verify(evenements).publier(argThat(Notifie.vers(Notifie.compte(1), TypeNotification.COMPTE, "RCCM illisible")));
        verify(utilisateurs, never()).save(any());
    }

    @Test
    void unDemandeurDejaRattacheAilleursNEstPasDeplace() {
        pharmacie.setStatut(StatutPharmacie.EN_ATTENTE);
        pharmacie.setDemandeurId(2L);
        when(utilisateurs.findById(2L)).thenReturn(Mono.just(pharmacien(2, 99L)));
        baseDeDonneesApplique();
        service.deciderAgrement(admin(3), 10L, DecisionAgrement.VALIDER, null).block();
        verify(utilisateurs, never()).save(any());
    }

    @Test
    void lAncienneRouteNeRemetPasEnAttente() {
        StepVerifier.create(service.changerStatut(admin(3), 10L, "EN_ATTENTE", null))
                .expectError(TransitionInterditeException.class).verify();
    }

    @Test
    void lItineraireEstRefuseDepuisLEtranger() {
        StepVerifier.create(service.itineraire(10L, null, 48.85, 2.35))
                .expectErrorMatches(e -> e instanceof IllegalArgumentException && e.getMessage().contains("hors du Cameroun"))
                .verify();
    }

    @Test
    void sansServiceDItineraireOnRenvoieUneLigneDroite() {
        when(cartographie.itineraire(3.87, 11.52, 3.8667, 11.5167)).thenReturn(Mono.empty());
        var r = service.itineraire(10L, null, 3.87, 11.52).block();
        assertThat(r.source()).isEqualTo("fallback");
        assertThat(r.geometrie()).hasSize(2);
    }
}
