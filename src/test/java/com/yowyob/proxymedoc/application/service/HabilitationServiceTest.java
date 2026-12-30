package com.yowyob.proxymedoc.application.service;

import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import com.yowyob.proxymedoc.domain.model.evenement.Cible;
import static org.mockito.ArgumentMatchers.argThat;
import static com.yowyob.proxymedoc.domain.model.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.application.port.out.HabilitationRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockageFichiersPort;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.FichierEnvoye;
import com.yowyob.proxymedoc.domain.model.Habilitation;
import com.yowyob.proxymedoc.domain.model.StatutHabilitation;
import com.yowyob.proxymedoc.domain.model.TypeFichier;
import com.yowyob.proxymedoc.domain.model.TypeHabilitation;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.service.CalculOuverture;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class HabilitationServiceTest {

    private HabilitationRepositoryPort habilitations;
    private StockageFichiersPort fichiers;
    private EvenementsPort evenements;
    private HabilitationService service;
    private final Utilisateur medecin = medecin(4);
    private final Utilisateur admin = admin(3);
    private final LocalDate aujourdHui = CalculOuverture.maintenant().toLocalDate();
    private final FichierEnvoye piece = new FichierEnvoye("ordre.pdf", "%PDF-1.4".getBytes());

    @BeforeEach
    void setUp() {
        habilitations = mock(HabilitationRepositoryPort.class);
        fichiers = mock(StockageFichiersPort.class);
        evenements = mock(EvenementsPort.class);
        when(evenements.publier(any())).thenReturn(Mono.empty());
        UtilisateurRepositoryPort utilisateurs = mock(UtilisateurRepositoryPort.class);
        service = new HabilitationService(habilitations, utilisateurs, fichiers, evenements,
                AuditMetierTestSupport.succes());
        when(habilitations.enCours(anyLong(), any())).thenReturn(Mono.empty());
        when(habilitations.save(any())).thenAnswer(inv -> {
            Habilitation h = inv.getArgument(0);
            h.setId(7L);
            return Mono.just(h);
        });
        when(fichiers.stocker(any(), eq("habilitations"), eq("pieces"), eq(TypeFichier.DOCUMENT)))
                .thenReturn(Mono.just("/uploads/habilitations/pieces/p1.pdf"));
        when(utilisateurs.findAllById(any())).thenReturn(Flux.just(medecin));
    }

    private Habilitation existante(StatutHabilitation statut, LocalDate expiration) {
        Habilitation h = Habilitation.demander(medecin, null, "OMC-1", List.of("/uploads/habilitations/pieces/a.pdf"),
                LocalDateTime.now());
        h.setId(7L);
        h.setStatut(statut);
        h.setDateExpiration(expiration);
        return h;
    }

    /** Simule la mise à jour conditionnelle de la base sur l'habilitation {@code h}. */
    private void base(Habilitation h) {
        when(habilitations.findById(7L)).thenReturn(Mono.just(h));
        when(habilitations.changerStatut(eq(7L), any(), any(), any(), any(), any(), any())).thenAnswer(inv -> {
            if (h.getStatut() != inv.getArgument(1)) {
                return Mono.just(false);
            }
            h.setStatut(inv.getArgument(2));
            h.setMotif(inv.getArgument(3));
            if (inv.getArgument(4) != null) {
                h.setDateExpiration(inv.getArgument(4));
            }
            return Mono.just(true);
        });
    }

    @Test
    void laDemandeStockeLesPiecesEtPrevientLesAdmins() {
        Habilitation h = service.demander(medecin, null, "OMC-1", List.of(piece)).block();
        assertThat(h.getType()).isEqualTo(TypeHabilitation.MEDECIN);
        assertThat(h.getStatut()).isEqualTo(StatutHabilitation.DEMANDEE);
        assertThat(h.references()).containsExactly("/uploads/habilitations/pieces/p1.pdf");
        verify(evenements).publier(argThat(Notifie.vers(Notifie.admins(), TypeNotification.COMPTE, "OMC-1")));
    }

    @Test
    void uneDemandeInvalideNeStockeAucunFichier() {
        StepVerifier.create(service.demander(patient(1), null, "X", List.of(piece)))
                .expectError(IllegalArgumentException.class).verify();
        StepVerifier.create(service.demander(medecin, null, "X", List.of(new FichierEnvoye("vide.pdf", new byte[0]))))
                .expectErrorMatches(e -> e.getMessage().contains("pièce")).verify();
        verify(fichiers, never()).stocker(any(), any(), any(), any());
    }

    @Test
    void pasDeuxDemandesEnCours() {
        when(habilitations.enCours(4L, TypeHabilitation.MEDECIN))
                .thenReturn(Mono.just(existante(StatutHabilitation.DEMANDEE, null)));
        StepVerifier.create(service.demander(medecin, null, "OMC-2", List.of(piece)))
                .expectErrorMatches(e -> e instanceof TransitionInterditeException && e.getMessage().contains("déjà en cours"))
                .verify();
        verify(fichiers, never()).stocker(any(), any(), any(), any());
    }

    @Test
    void uneHabilitationExpireeEstArchiveePuisRemplacee() {
        Habilitation expiree = existante(StatutHabilitation.VALIDEE, aujourdHui.minusDays(1));
        when(habilitations.enCours(4L, TypeHabilitation.MEDECIN)).thenReturn(Mono.just(expiree));
        base(expiree);
        Habilitation nouvelle = service.demander(medecin, null, "OMC-2", List.of(piece)).block();
        assertThat(expiree.getStatut()).isEqualTo(StatutHabilitation.EXPIREE);
        assertThat(nouvelle.getNumero()).isEqualTo("OMC-2");
    }

    @Test
    void lAdminValideAvecUneDateDExpiration() {
        Habilitation h = existante(StatutHabilitation.DEMANDEE, null);
        base(h);
        var d = service.valider(admin, 7L, aujourdHui.plusYears(1)).block();
        assertThat(d.habilitation().getStatut()).isEqualTo(StatutHabilitation.VALIDEE);
        assertThat(d.titulaire()).isSameAs(medecin);
        verify(habilitations).changerStatut(eq(7L), eq(StatutHabilitation.DEMANDEE), eq(StatutHabilitation.VALIDEE),
                isNull(), eq(aujourdHui.plusYears(1)), eq(3L), any());
        verify(evenements).publier(argThat(Notifie.vers(Notifie.compte(4), TypeNotification.COMPTE, "validée jusqu'au")));
    }

    @Test
    void validerSansDateEstRefuse() {
        base(existante(StatutHabilitation.DEMANDEE, null));
        StepVerifier.create(service.valider(admin, 7L, null)).expectError(IllegalArgumentException.class).verify();
    }

    @Test
    void rejetEtSuspensionExigentUnMotif() {
        base(existante(StatutHabilitation.DEMANDEE, null));
        StepVerifier.create(service.rejeter(admin, 7L, " ")).expectError(IllegalArgumentException.class).verify();
        StepVerifier.create(service.suspendre(admin, 7L, null)).expectError(IllegalArgumentException.class).verify();
        verify(habilitations, never()).changerStatut(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void laSuspensionRetireImmediatementLeDroitDePrescrire() {
        Habilitation h = existante(StatutHabilitation.VALIDEE, aujourdHui.plusYears(1));
        base(h);
        when(habilitations.enCours(4L, TypeHabilitation.MEDECIN)).thenReturn(Mono.just(h));
        assertThat(service.estMedecinHabilite(medecin).block()).isTrue();
        service.suspendre(admin, 7L, "Radiation de l'Ordre").block();
        assertThat(service.estMedecinHabilite(medecin).block()).isFalse();
        verify(evenements).publier(argThat(Notifie.vers(Notifie.compte(4), TypeNotification.COMPTE, "plus émettre")));
        service.reactiver(admin, 7L).block();
        assertThat(service.estMedecinHabilite(medecin).block()).isTrue();
    }

    @Test
    void uneHabilitationExpireeNePermetPlusDePrescrire() {
        when(habilitations.enCours(4L, TypeHabilitation.MEDECIN))
                .thenReturn(Mono.just(existante(StatutHabilitation.VALIDEE, aujourdHui.minusDays(1))));
        assertThat(service.estMedecinHabilite(medecin).block()).isFalse();
    }

    @Test
    void sansHabilitationOuAvecUnAutreRolePasDeDroit() {
        assertThat(service.estMedecinHabilite(medecin).block()).isFalse();
        assertThat(service.estMedecinHabilite(patient(1)).block()).isFalse();
        assertThat(service.estPharmacienHabilite(medecin).block()).isFalse();
    }

    @Test
    void deuxAdminsSimultanesUnSeulGagne() {
        Habilitation h = existante(StatutHabilitation.DEMANDEE, null);
        when(habilitations.findById(7L)).thenReturn(Mono.just(h));
        when(habilitations.changerStatut(eq(7L), any(), any(), any(), any(), any(), any())).thenReturn(Mono.just(false));
        StepVerifier.create(service.rejeter(admin, 7L, "Pièce illisible"))
                .expectErrorMatches(e -> e instanceof TransitionInterditeException && e.getMessage().contains("autre administrateur"))
                .verify();
        verify(evenements, never()).publier(argThat(Notifie.versGenre(Cible.Compte.class)));
    }

    @Test
    void piecesNumeroteesAPartirDeUn() {
        base(existante(StatutHabilitation.DEMANDEE, null));
        when(fichiers.lire("/uploads/habilitations/pieces/a.pdf"))
                .thenReturn(Mono.just(new StockageFichiersPort.FichierStocke(new byte[] {1}, "application/pdf")));
        assertThat(service.piece(7L, 1).block().contentType()).isEqualTo("application/pdf");
        StepVerifier.create(service.piece(7L, 2)).expectErrorMatches(e -> e.getMessage().contains("introuvable")).verify();
        StepVerifier.create(service.piece(7L, 0)).expectErrorMatches(e -> e.getMessage().contains("introuvable")).verify();
    }
}
