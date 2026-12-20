package com.yowyob.proxymedoc.application.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import com.yowyob.proxymedoc.application.port.out.HabilitationPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.exception.RessourceMasqueeException;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.TypeHabilitation;
import com.yowyob.proxymedoc.domain.model.Utilisateur;

/** IDN-07 : rôle → 403, objet d'un tiers → 404 masqué, habilitation relue à chaque appel. */
class ControleAccesTest {

    private static Utilisateur user(long id, Role role, Long pharmacieId) {
        Utilisateur u = new Utilisateur();
        u.setId(id);
        u.setRole(role);
        u.setPharmacieId(pharmacieId);
        return u;
    }

    @Test
    void leRoleInsuffisantDonne403() {
        StepVerifier.create(ControleAcces.exigerRole(user(1, Role.PATIENT, null), "x", Role.MEDECIN))
                .expectErrorMatches(e -> e instanceof AccesRefuseException && e.getMessage().equals("Réservé aux médecins"))
                .verify();
        StepVerifier.create(ControleAcces.exigerRole(null, "x", Role.PATIENT)).expectError(AccesRefuseException.class).verify();
        StepVerifier.create(ControleAcces.exigerRole(user(1, Role.MEDECIN, null), "x", Role.PATIENT, Role.MEDECIN))
                .expectNextCount(1).verifyComplete();
        StepVerifier.create(ControleAcces.exigerAdmin(user(1, Role.PHARMACIE, 3L), "x")).expectError(AccesRefuseException.class).verify();
    }

    @Test
    void lOfficineExigeUnPharmacienRattache() {
        StepVerifier.create(ControleAcces.exigerOfficine(user(1, Role.PHARMACIE, 7L), "x")).expectNext(7L).verifyComplete();
        StepVerifier.create(ControleAcces.exigerOfficine(user(1, Role.PHARMACIE, null), "x")).expectError(AccesRefuseException.class).verify();
        StepVerifier.create(ControleAcces.exigerOfficine(user(1, Role.PATIENT, 7L), "x")).expectError(AccesRefuseException.class).verify();
    }

    @Test
    void lObjetDUnTiersEstMasqueEtLAbsentIntrouvable() {
        Utilisateur moi = user(1, Role.PATIENT, null);
        StepVerifier.create(ControleAcces.exigerAcces(Mono.just("a-moi"), moi, (u, o) -> true, "lire", "Objet"))
                .expectNext("a-moi").verifyComplete();
        StepVerifier.create(ControleAcces.exigerAcces(Mono.just("a-un-autre"), moi, (u, o) -> false, "lire", "Objet"))
                .expectErrorMatches(e -> e instanceof RessourceMasqueeException m
                        && m.getMessage().equals("Objet introuvable") && "lire".equals(m.action()))
                .verify();
        StepVerifier.create(ControleAcces.exigerAcces(Mono.<String>empty(), moi, (u, o) -> true, "lire", "Objet"))
                .expectErrorMatches(e -> e instanceof IntrouvableException && !(e instanceof RessourceMasqueeException))
                .verify();
        // Règle asynchrone sans réponse : refus par défaut.
        StepVerifier.create(ControleAcces.exigerAccesAsync(Mono.just("x"), moi, (u, o) -> Mono.empty(), "lire", "Objet"))
                .expectError(RessourceMasqueeException.class).verify();
    }

    @Test
    void lHabilitationEstRelueAChaqueAppel() {
        HabilitationPort port = mock(HabilitationPort.class);
        ControleAcces controle = new ControleAcces(port);
        Utilisateur medecin = user(4, Role.MEDECIN, null);
        when(port.estMedecinHabilite(any())).thenReturn(Mono.just(true), Mono.just(false));
        StepVerifier.create(controle.exigerHabilitation(medecin, TypeHabilitation.MEDECIN, "prescrire"))
                .expectNext(medecin).verifyComplete();
        // Suspendue entre-temps : le retrait s'applique tout de suite.
        StepVerifier.create(controle.exigerHabilitation(medecin, TypeHabilitation.MEDECIN, "prescrire"))
                .expectError(AccesRefuseException.class).verify();
        when(port.estPharmacienHabilite(any())).thenReturn(Mono.empty());
        StepVerifier.create(controle.exigerHabilitation(user(5, Role.PHARMACIE, 2L), TypeHabilitation.PHARMACIEN_TITULAIRE, "délivrer"))
                .expectError(AccesRefuseException.class).verify();
    }
}
