package com.yowyob.proxymedoc.application.service;

import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import com.yowyob.proxymedoc.domain.model.evenement.Cible;
import static org.mockito.ArgumentMatchers.argThat;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import com.yowyob.proxymedoc.application.port.out.MembreOfficineRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.RessourceMasqueeException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.Fixtures;
import com.yowyob.proxymedoc.domain.model.MembreOfficine;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.RoleOfficine;
import com.yowyob.proxymedoc.domain.model.StatutMembre;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import com.yowyob.proxymedoc.domain.model.Utilisateur;

/** IDN-06 : invitation, acceptation, retrait du personnel d'officine. */
class PersonnelServiceTest {

    private final MembreOfficineRepositoryPort membres = mock(MembreOfficineRepositoryPort.class);
    private final UtilisateurRepositoryPort utilisateurs = mock(UtilisateurRepositoryPort.class);
    private final PharmacieRepositoryPort pharmacies = mock(PharmacieRepositoryPort.class);
    private final EvenementsPort evenements = mock(EvenementsPort.class);
    private final PersonnelService service = new PersonnelService(membres, utilisateurs, pharmacies, evenements, AuditMetierTestSupport.succes());

    private final Utilisateur titulaire = Fixtures.pharmacien(2, 10L);
    private final Utilisateur invite = Fixtures.patient(5);

    @BeforeEach
    void setUp() {
        when(evenements.publier(any())).thenReturn(Mono.empty());
        when(pharmacies.findById(10L)).thenReturn(Mono.just(Fixtures.pharmacie(10, StatutPharmacie.VALIDEE)));
        when(pharmacies.findAllById(any())).thenReturn(Flux.just(Fixtures.pharmacie(10, StatutPharmacie.VALIDEE)));
        when(utilisateurs.findByEmail(any())).thenReturn(Mono.empty());
        when(membres.enCours(any(), any())).thenReturn(Mono.empty());
        when(membres.enCoursDe(any())).thenReturn(Flux.empty());
        when(membres.save(any())).thenAnswer(i -> {
            MembreOfficine m = i.getArgument(0);
            m.setId(30L);
            return Mono.just(m);
        });
    }

    private MembreOfficine invitation(StatutMembre statut) {
        MembreOfficine m = MembreOfficine.inviter(10L, invite.getEmail(), RoleOfficine.PREPARATEUR, 2L, LocalDateTime.now());
        m.setId(30L);
        m.setStatut(statut);
        return m;
    }

    @Test
    void leTitulaireInviteUnCompteExistantQuiEstNotifie() {
        when(utilisateurs.findByEmail("patient5@test.cm")).thenReturn(Mono.just(invite));
        var membre = service.inviter(titulaire, " Patient5@Test.cm ", null).block();
        assertThat(membre.statut()).isEqualTo(StatutMembre.INVITE);
        assertThat(membre.role()).isEqualTo(RoleOfficine.PREPARATEUR);
        assertThat(membre.compte()).isSameAs(invite);
        ArgumentCaptor<MembreOfficine> saved = ArgumentCaptor.forClass(MembreOfficine.class);
        verify(membres).save(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("patient5@test.cm");
        assertThat(saved.getValue().getInvitePar()).isEqualTo(2L);
        verify(evenements).publier(argThat(Notifie.vers(Notifie.compte(5), TypeNotification.COMPTE, "préparateur")));
    }

    @Test
    void uneAdresseSansCompteEstInviteeQuandMeme() {
        var membre = service.inviter(titulaire, "nouveau@test.cm", "TITULAIRE").block();
        assertThat(membre.compte()).isNull();
        assertThat(membre.role()).isEqualTo(RoleOfficine.TITULAIRE);
        verify(evenements, never()).publier(argThat(Notifie.versGenre(Cible.Compte.class)));
    }

    @Test
    void lePreparateurEtLePatientNInvitentPas() {
        Utilisateur preparateur = Fixtures.patient(6).enContexte(Role.PHARMACIE, 10L, RoleOfficine.PREPARATEUR);
        StepVerifier.create(service.inviter(preparateur, "a@test.cm", null)).expectError(AccesRefuseException.class).verify();
        StepVerifier.create(service.inviter(invite, "a@test.cm", null)).expectError(AccesRefuseException.class).verify();
        StepVerifier.create(service.personnel(preparateur)).expectError(AccesRefuseException.class).verify();
        verify(membres, never()).save(any());
    }

    @Test
    void doublonsMedecinsEtFondateurRefuses() {
        when(membres.enCours(10L, "patient5@test.cm")).thenReturn(Mono.just(invitation(StatutMembre.INVITE)));
        StepVerifier.create(service.inviter(titulaire, "patient5@test.cm", null))
                .expectErrorMatches(e -> e instanceof TransitionInterditeException && e.getMessage().contains("déjà en attente"))
                .verify();
        when(utilisateurs.findByEmail("medecin4@test.cm")).thenReturn(Mono.just(Fixtures.medecin(4)));
        StepVerifier.create(service.inviter(titulaire, "medecin4@test.cm", null)).expectError(TransitionInterditeException.class).verify();
        when(utilisateurs.findByEmail("pharma2@test.cm")).thenReturn(Mono.just(titulaire));
        StepVerifier.create(service.inviter(titulaire, "pharma2@test.cm", null)).expectError(TransitionInterditeException.class).verify();
        verify(membres, never()).save(any());
    }

    @Test
    void auPlusVingtMembres() {
        when(membres.enCoursDe(10L)).thenReturn(Flux.range(0, PersonnelService.MEMBRES_MAX).map(i -> invitation(StatutMembre.ACTIF)));
        StepVerifier.create(service.inviter(titulaire, "a@test.cm", null)).expectError(TransitionInterditeException.class).verify();
    }

    @Test
    void lePersonnelListeLeFondateurPuisLesMembres() {
        MembreOfficine actif = invitation(StatutMembre.ACTIF);
        actif.setUtilisateurId(5L);
        when(utilisateurs.findByPharmacieId(10L)).thenReturn(Flux.just(titulaire));
        when(membres.enCoursDe(10L)).thenReturn(Flux.just(actif));
        when(utilisateurs.findAllById(any())).thenReturn(Flux.just(invite));
        var liste = service.personnel(titulaire).block();
        assertThat(liste).hasSize(2);
        assertThat(liste.get(0).fondateur()).isTrue();
        assertThat(liste.get(0).id()).isNull();
        assertThat(liste.get(1).compte()).isSameAs(invite);
    }

    @Test
    void retirerUnMembreDUneAutreOfficineEstMasque() {
        MembreOfficine ailleurs = invitation(StatutMembre.ACTIF);
        ailleurs.setPharmacieId(99L);
        when(membres.findById(30L)).thenReturn(Mono.just(ailleurs));
        StepVerifier.create(service.retirer(titulaire, 30L)).expectError(RessourceMasqueeException.class).verify();
        verify(membres, never()).changerStatut(anyLong(), any(), any(), any(), any(), any());
    }

    @Test
    void retirerUnMembreActifLeNotifieEtAnnulerUneInvitation() {
        MembreOfficine actif = invitation(StatutMembre.ACTIF);
        actif.setUtilisateurId(5L);
        when(membres.findById(30L)).thenReturn(Mono.just(actif));
        when(membres.changerStatut(eq(30L), eq(StatutMembre.ACTIF), eq(StatutMembre.RETIRE), any(), eq(2L), any()))
                .thenReturn(Mono.just(true));
        service.retirer(titulaire, 30L).block();
        verify(evenements).publier(argThat(Notifie.vers(Notifie.compte(5), TypeNotification.COMPTE, "ne faites plus partie")));

        when(membres.findById(31L)).thenReturn(Mono.just(invitation(StatutMembre.INVITE)));
        when(membres.changerStatut(eq(30L), eq(StatutMembre.INVITE), eq(StatutMembre.ANNULE), any(), eq(2L), any()))
                .thenReturn(Mono.just(true));
        service.retirer(titulaire, 31L).block();
        verify(membres).changerStatut(eq(30L), eq(StatutMembre.INVITE), eq(StatutMembre.ANNULE), any(), eq(2L), any());
    }

    @Test
    void lInviteAccepteEtDevientActif() {
        MembreOfficine m = invitation(StatutMembre.INVITE);
        MembreOfficine apres = invitation(StatutMembre.ACTIF);
        apres.setUtilisateurId(5L);
        when(membres.findById(30L)).thenReturn(Mono.just(m), Mono.just(apres));
        when(membres.changerStatut(eq(30L), eq(StatutMembre.INVITE), eq(StatutMembre.ACTIF), eq(5L), any(), any()))
                .thenReturn(Mono.just(true));
        var inv = service.accepter(invite, 30L).block();
        assertThat(inv.membre().getStatut()).isEqualTo(StatutMembre.ACTIF);
        assertThat(inv.pharmacieNom()).isNotBlank();
        verify(evenements).publier(argThat(Notifie.vers(Notifie.officine(10), TypeNotification.COMPTE, "a rejoint")));
    }

    @Test
    void uneInvitationDUnAutreEstMasqueeEtUneDoubleReponsePerd() {
        when(membres.findById(30L)).thenReturn(Mono.just(invitation(StatutMembre.INVITE)));
        StepVerifier.create(service.accepter(Fixtures.patient(6), 30L)).expectError(RessourceMasqueeException.class).verify();
        when(membres.changerStatut(eq(30L), any(), any(), any(), any(), any())).thenReturn(Mono.just(false));
        StepVerifier.create(service.refuser(invite, 30L)).expectError(TransitionInterditeException.class).verify();
        when(membres.findById(32L)).thenReturn(Mono.just(invitation(StatutMembre.ANNULE)));
        StepVerifier.create(service.accepter(invite, 32L)).expectError(TransitionInterditeException.class).verify();
    }

    @Test
    void mesInvitationsNeGardeQueCellesDuCompte() {
        MembreOfficine autre = MembreOfficine.inviter(10L, "autre@test.cm", null, 2L, LocalDateTime.now());
        when(membres.invitationsPour(5L, "patient5@test.cm")).thenReturn(Flux.just(invitation(StatutMembre.INVITE), autre));
        List<?> liste = service.mesInvitations(invite).block();
        assertThat(liste).hasSize(1);
    }
}
