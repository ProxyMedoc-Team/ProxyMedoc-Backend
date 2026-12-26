package com.yowyob.proxymedoc.domain.model;

import static com.yowyob.proxymedoc.domain.model.Fixtures.admin;
import static com.yowyob.proxymedoc.domain.model.Fixtures.patient;
import static com.yowyob.proxymedoc.domain.model.Fixtures.pharmacien;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;

/** Bloc 7 : règles de la demande d'effacement, du signalement et de l'anonymisation du compte. */
class Bloc7DomaineTest {

    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2027, 1, 15, 10, 0);

    // ------------------------------------------------------------------ CNF-02

    @Test
    void uneDemandeDEffacementSeDecideUneSeuleFoisEtToujoursAvecUnMotif() {
        DemandeEffacement d = DemandeEffacement.demander(patient(1), "  ", MAINTENANT);
        assertThat(d.getStatut()).isEqualTo(DemandeEffacement.Statut.EN_ATTENTE);
        assertThat(d.getMotifDemande()).isNull();

        assertThatThrownBy(() -> d.decider(admin(3), true, "  ", MAINTENANT)).isInstanceOf(IllegalArgumentException.class);
        d.decider(admin(3), false, " Ordonnance en cours de délivrance ", MAINTENANT);
        assertThat(d.getStatut()).isEqualTo(DemandeEffacement.Statut.REFUSEE);
        assertThat(d.getMotifDecision()).isEqualTo("Ordonnance en cours de délivrance");
        assertThat(d.getDecidePar()).isEqualTo(3L);

        assertThatThrownBy(() -> d.decider(admin(3), true, "Revue", MAINTENANT))
                .isInstanceOf(TransitionInterditeException.class);
    }

    @Test
    void lAnonymisationEffaceLIdentiteMaisGardeLeLienAuCompteYowyob() {
        Utilisateur u = patient(7);
        u.setKernelSubject("sub-7");
        u.setTelephone("+237 699 00 00 00");
        u.setDateNaissance(LocalDate.of(1990, 5, 1));

        u.anonymiser(MAINTENANT);

        assertThat(u.estAnonymise()).isTrue();
        assertThat(u.getNom()).isEqualTo(Utilisateur.NOM_ANONYME);
        assertThat(u.getPrenom()).isNull();
        assertThat(u.getTelephone()).isNull();
        assertThat(u.getDateNaissance()).isNull();
        assertThat(u.getEmail()).isEqualTo("efface-7@anonyme.invalid");
        assertThat(u.getKernelSubject()).isEqualTo("sub-7");
        // La vue en contexte garde le marqueur.
        assertThat(u.enContexte(Role.PATIENT, null, null).estAnonymise()).isTrue();
    }

    // ------------------------------------------------------------------ SIG-01

    @Test
    void unSignalementSeTraiteUneSeuleFois() {
        Signalement s = Signalement.signaler(patient(1), 10L, Signalement.Type.PRIX, null, " Le prix affiché est faux ",
                MAINTENANT);
        assertThat(s.getMessage()).isEqualTo("Le prix affiché est faux");
        assertThat(s.getStatut()).isEqualTo(Signalement.Statut.OUVERT);

        s.traiter(pharmacien(2, 10L), "Corrigé, merci", MAINTENANT);
        assertThat(s.getStatut()).isEqualTo(Signalement.Statut.TRAITE);
        assertThat(s.getTraitePar()).isEqualTo(2L);
        assertThatThrownBy(() -> s.traiter(pharmacien(2, 10L), "Encore", MAINTENANT))
                .isInstanceOf(TransitionInterditeException.class);
    }

    @Test
    void unSignalementExigeUneOfficineUnTypeConnuEtUnMessage() {
        assertThatThrownBy(() -> Signalement.signaler(patient(1), null, Signalement.Type.PRIX, null, "x", MAINTENANT))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Signalement.signaler(patient(1), 10L, null, null, "x", MAINTENANT))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Signalement.signaler(patient(1), 10L, Signalement.Type.STOCK, null, "  ", MAINTENANT))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Signalement.signaler(patient(1), 10L, Signalement.Type.STOCK, null,
                "x".repeat(Signalement.TEXTE_MAX + 1), MAINTENANT)).isInstanceOf(IllegalArgumentException.class);
        assertThat(Signalement.type(" horaires ")).isEqualTo(Signalement.Type.HORAIRES);
        assertThatThrownBy(() -> Signalement.type("ADRESSE")).isInstanceOf(IllegalArgumentException.class);
    }
}
