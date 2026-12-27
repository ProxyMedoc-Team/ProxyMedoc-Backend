package com.yowyob.proxymedoc.application.service;

import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import static org.mockito.ArgumentMatchers.argThat;
import static com.yowyob.proxymedoc.domain.model.Fixtures.*;
import reactor.core.publisher.Flux;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.FichierEnvoye;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.application.port.in.ProfilsUseCase.DemandeInscription;
import com.yowyob.proxymedoc.application.port.in.ProfilsUseCase.Identite;
import com.yowyob.proxymedoc.application.port.out.OrganisationKernelPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockageFichiersPort;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class ProfilServiceTest {

    private UtilisateurRepositoryPort utilisateurs;
    private PharmacieRepositoryPort pharmacies;
    private EvenementsPort evenements;
    private ProfilService service;
    private OrganisationKernelPort organisations;

    @BeforeEach
    void setUp() {
        utilisateurs = mock(UtilisateurRepositoryPort.class);
        pharmacies = mock(PharmacieRepositoryPort.class);
        evenements = mock(EvenementsPort.class);
        when(evenements.publier(any())).thenReturn(Mono.empty());
        organisations = mock(OrganisationKernelPort.class);
        when(organisations.creer(any(), any())).thenReturn(Mono.empty());
        StockageFichiersPort fichiers = mock(StockageFichiersPort.class);
        when(fichiers.stocker(any(), any(), any(), any())).thenReturn(Mono.just("/uploads/pharmacies/documents/x.pdf"));
        when(pharmacies.parDemandeur(any())).thenReturn(Flux.empty());
        service = new ProfilService(utilisateurs, pharmacies, fichiers, organisations,
                evenements, List.of("Admin@ProxyMedoc.cm"),
                new ResolutionContexte(org.mockito.Mockito.mock(com.yowyob.proxymedoc.application.port.out.MembreOfficineRepositoryPort.class)));
        when(utilisateurs.findByKernelSubject(any())).thenReturn(Mono.empty());
        when(utilisateurs.findByEmail(any())).thenReturn(Mono.empty());
        when(utilisateurs.save(any())).thenAnswer(inv -> {
            Utilisateur u = inv.getArgument(0);
            if (u.getId() == null) u.setId(5L);
            return Mono.just(u);
        });
        when(pharmacies.save(any())).thenAnswer(inv -> {
            Pharmacie p = inv.getArgument(0);
            if (p.getId() == null) p.setId(10L);
            return Mono.just(p);
        });
    }

    private static DemandeInscription demande(String role, Double lat, Double lon) {
        return new DemandeInscription(role, "Mbarga", "Paul", "paul@test.cm", "690000000", "Pharmacie Bastos",
                null, "LIC-1", null, "12 rue Bastos", "Bastos", "Yaoundé", null, lat, lon, null, false, null,
                null, null, List.of());
    }

    @Test
    void unEmailAdminConfigureRecoitUnProfilAdmin() {
        Utilisateur u = service.resoudre(new Identite("kernel-1", "admin@proxymedoc.cm")).block();
        assertThat(u.getRole()).isEqualTo(Role.ADMIN);
    }

    @Test
    void unCompteSansProfilNEstPasResolu() {
        assertThat(service.resoudre(new Identite("kernel-2", "x@test.cm")).blockOptional()).isEmpty();
    }

    @Test
    void lInscriptionPharmacieCreeUnePharmacieEnAttenteEtPrevientLesAdmins() {
        var cree = service.inscrire(demande("pharmacie", 3.87, 11.51), new Identite("kernel-3", "paul@test.cm"), "jeton").block();
        assertThat(cree.utilisateur().getRole()).isEqualTo(Role.PHARMACIE);
        assertThat(cree.utilisateur().getPharmacieId()).isEqualTo(10L);
        assertThat(cree.pharmacie().getStatut()).isEqualTo(StatutPharmacie.EN_ATTENTE);
        assertThat(cree.pharmacie().getAdresse()).isEqualTo("12 rue Bastos, Bastos, Yaoundé");
        verify(evenements).publier(argThat(Notifie.vers(Notifie.admins(), TypeNotification.COMPTE, "Nouvelle demande d'ouverture d'officine : « Pharmacie Bastos » (Yaoundé)")));
    }

    @Test
    void unePharmacieHorsDuCamerounEstRefusee() {
        StepVerifier.create(service.verifier(demande("pharmacie", 48.85, 2.35)))
                .expectErrorMatches(e -> e.getMessage().contains("Cameroun")).verify();
    }

    @Test
    void leRoleAdminNePeutPasEtreDemande() {
        StepVerifier.create(service.verifier(demande("admin", null, null)))
                .expectErrorMatches(e -> e.getMessage().contains("Rôle invalide")).verify();
    }

    private static DemandeInscription demandeAvecEmail(String role, String email) {
        return new DemandeInscription(role, "Admin", null, email, null, "Pharmacie X", null, "LIC-9", null,
                null, null, "Yaoundé", null, 3.87, 11.51, null, false, null, null, null, List.of());
    }

    @Test
    void uneAdresseAdminQuiSInscritDevientAdmin() {
        var cree = service.inscrire(demandeAvecEmail("patient", "ADMIN@proxymedoc.cm"), new Identite("dev|1", "admin@proxymedoc.cm"), null).block();
        assertThat(cree.utilisateur().getRole()).isEqualTo(Role.ADMIN);
        assertThat(cree.pharmacie()).isNull();
    }

    @Test
    void uneAdresseAdminNePeutPasInscrireUnePharmacie() {
        StepVerifier.create(service.inscrire(demandeAvecEmail("pharmacie", "admin@proxymedoc.cm"), new Identite("dev|2", "admin@proxymedoc.cm"), null))
                .expectErrorMatches(e -> e.getMessage().contains("réservée à l'administration")).verify();
    }

    @Test
    void unCompteDejaInscritEstRefuse() {
        when(utilisateurs.findByKernelSubject("kernel-4")).thenReturn(Mono.just(new Utilisateur()));
        StepVerifier.create(service.inscrire(demande("patient", null, null), new Identite("kernel-4", "paul@test.cm"), null))
                .expectErrorMatches(e -> e.getMessage().contains("déjà un profil")).verify();
    }

    /** Faille B1 : un compte connecté ne peut pas s'attribuer une adresse de ADMIN_EMAILS. */
    @Test
    void uneAdresseAdminSaisieParUnAutreCompteEstRefusee() {
        StepVerifier.create(service.inscrire(demandeAvecEmail("patient", "admin@proxymedoc.cm"),
                        new Identite("kernel-attaquant", "pirate@test.cm"), "jeton"))
                .expectErrorMatches(e -> e instanceof IllegalArgumentException
                        && e.getMessage().contains("celle du compte connecté"))
                .verify();
        verify(utilisateurs, never()).save(any());
    }

    @Test
    void lEmailDuProfilEstCeluiDuJetonQuandLaSaisieEstVide() {
        var cree = service.inscrire(demandeAvecEmail("patient", ""), new Identite("kernel-5", "Paul@Test.cm"), "jeton").block();
        assertThat(cree.utilisateur().getEmail()).isEqualTo("paul@test.cm");
        assertThat(cree.utilisateur().getRole()).isEqualTo(Role.PATIENT);
    }

    @Test
    void sansEmailDansLeJetonLaSaisieNePromeutJamaisAdmin() {
        var cree = service.inscrire(demandeAvecEmail("patient", "admin@proxymedoc.cm"), new Identite("kernel-6", null), "jeton").block();
        assertThat(cree.utilisateur().getRole()).isEqualTo(Role.PATIENT);
    }

    // ------------------------------------------------------------------ PHA-01 : demande d'ouverture

    private static final FichierEnvoye PDF = new FichierEnvoye("doc.pdf", "%PDF-1.4".getBytes());

    private static DemandeInscription officine(Double lat, Double lon, FichierEnvoye agrement, FichierEnvoye rc) {
        return new DemandeInscription("pharmacie", null, null, null, null, "Pharmacie du Lac", "690000001",
                "LIC-9", null, "Rue du Lac", "Bastos", "Yaoundé", null, lat, lon, null, false, null,
                agrement, rc, List.of());
    }

    @Test
    void unPatientDemandeUneOfficineQuiResteEnAttente() {
        Pharmacie p = service.demanderOfficine(patient(1), officine(3.87, 11.51, PDF, PDF), "jeton").block();
        assertThat(p.getStatut()).isEqualTo(StatutPharmacie.EN_ATTENTE);
        assertThat(p.getDemandeurId()).isEqualTo(1L);
        assertThat(p.getAgrementMinsante()).isNotNull();
        // Le demandeur ne devient titulaire qu'à la validation : son profil n'est pas touché ici.
        verify(utilisateurs, never()).save(any());
        verify(evenements).publier(argThat(Notifie.vers(Notifie.admins(), TypeNotification.COMPTE, "demande d'ouverture d'officine : « Pharmacie du Lac »")));
    }

    @Test
    void lesDocumentsEtLaPositionSontObligatoires() {
        StepVerifier.create(service.demanderOfficine(patient(1), officine(3.87, 11.51, PDF, null), "j"))
                .expectErrorMatches(e -> e.getMessage().contains("registre de commerce")).verify();
        StepVerifier.create(service.demanderOfficine(patient(1), officine(null, null, PDF, PDF), "j"))
                .expectErrorMatches(e -> e.getMessage().contains("carte")).verify();
        StepVerifier.create(service.demanderOfficine(patient(1), officine(48.85, 2.35, PDF, PDF), "j"))
                .expectErrorMatches(e -> e.getMessage().contains("Cameroun")).verify();
        verify(pharmacies, never()).save(any());
    }

    @Test
    void uneSeuleDemandeEnAttente() {
        when(pharmacies.parDemandeur(1L)).thenReturn(Flux.just(pharmacie(10, StatutPharmacie.EN_ATTENTE)));
        StepVerifier.create(service.demanderOfficine(patient(1), officine(3.87, 11.51, PDF, PDF), "j"))
                .expectError(TransitionInterditeException.class).verify();
    }

    @Test
    void apresUnRejetUneNouvelleDemandeEstPossible() {
        when(pharmacies.parDemandeur(1L)).thenReturn(Flux.just(pharmacie(10, StatutPharmacie.REJETEE)));
        assertThat(service.demanderOfficine(patient(1), officine(3.87, 11.51, PDF, PDF), "j").block()).isNotNull();
    }

    @Test
    void unPharmacienOuUnMedecinNeDemandePasDOfficine() {
        StepVerifier.create(service.demanderOfficine(pharmacien(2, 10L), officine(3.87, 11.51, PDF, PDF), "j"))
                .expectError(AccesRefuseException.class).verify();
        StepVerifier.create(service.demanderOfficine(medecin(4), officine(3.87, 11.51, PDF, PDF), "j"))
                .expectError(AccesRefuseException.class).verify();
    }

    /** Revue blocs 1-2 : les officines restées sans organisation Yowyob sont rattrapées à la connexion. */
    @Test
    void rattrapeLesOrganisationsManquantes_horsDemandesRejeteesEtDejaRattachees() {
        Pharmacie sienne = pharmacie(10, StatutPharmacie.EN_ATTENTE);
        Pharmacie demandee = pharmacie(11, StatutPharmacie.EN_ATTENTE);
        demandee.setDemandeurId(2L);
        Pharmacie rejetee = pharmacie(12, StatutPharmacie.REJETEE);
        Pharmacie dejaRattachee = pharmacie(13, StatutPharmacie.VALIDEE);
        dejaRattachee.setOrganisationId(java.util.UUID.randomUUID());
        when(pharmacies.findById(10L)).thenReturn(Mono.just(sienne));
        when(pharmacies.parDemandeur(2L)).thenReturn(Flux.just(sienne, demandee, rejetee, dejaRattachee));
        java.util.UUID idOrg = java.util.UUID.randomUUID();
        when(organisations.creer(any(), any())).thenReturn(Mono.just(idOrg));
        when(organisations.creer(org.mockito.ArgumentMatchers.argThat(p -> p != null && p.getId() == 11L), any()))
                .thenReturn(Mono.error(new IllegalStateException("403 Forbidden")));

        StepVerifier.create(service.rattraperOrganisations(pharmacien(2, 10L), "jeton"))
                .expectNext(1L).verifyComplete();
        assertThat(sienne.getOrganisationId()).isEqualTo(idOrg);
        assertThat(demandee.getOrganisationId()).isNull(); // échec journalisé, retenté plus tard
        org.mockito.Mockito.verify(organisations, org.mockito.Mockito.times(2)).creer(any(), any());

        // Sans jeton (ou sans compte), rien n'est tenté.
        StepVerifier.create(service.rattraperOrganisations(pharmacien(2, 10L), null)).expectNext(0L).verifyComplete();
    }
}
