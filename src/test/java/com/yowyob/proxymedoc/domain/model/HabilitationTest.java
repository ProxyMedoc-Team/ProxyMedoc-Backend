package com.yowyob.proxymedoc.domain.model;

import static com.yowyob.proxymedoc.domain.model.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;

class HabilitationTest {

    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 19, 10, 0);
    private static final LocalDate AUJOURDHUI = MAINTENANT.toLocalDate();

    private static Habilitation validee(LocalDate expiration) {
        Habilitation h = Habilitation.demander(medecin(4), null, "OMC-123", List.of("/uploads/habilitations/pieces/a.pdf"), MAINTENANT);
        h.setStatut(StatutHabilitation.VALIDEE);
        h.setDateExpiration(expiration);
        return h;
    }

    @Test
    void leTypeSeDeduitDuRole() {
        assertThat(Habilitation.demander(medecin(4), null, " OMC-1 ", List.of("a"), MAINTENANT).getType())
                .isEqualTo(TypeHabilitation.MEDECIN);
        Habilitation h = Habilitation.demander(pharmacien(2, 10L), null, "ONPC-9", List.of("a", "b"), MAINTENANT);
        assertThat(h.getType()).isEqualTo(TypeHabilitation.PHARMACIEN_TITULAIRE);
        assertThat(h.getNumero()).isEqualTo("ONPC-9");
        assertThat(h.references()).containsExactly("a", "b");
        assertThat(h.getStatut()).isEqualTo(StatutHabilitation.DEMANDEE);
    }

    @Test
    void unMedecinNeDemandePasUneHabilitationDePharmacien() {
        assertThatThrownBy(() -> Habilitation.demander(medecin(4), TypeHabilitation.PHARMACIEN_TITULAIRE, "X", List.of("a"), MAINTENANT))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("MEDECIN");
    }

    @Test
    void niLePatientNiLAdminNeDemandent() {
        assertThatThrownBy(() -> Habilitation.demander(patient(1), null, "X", List.of("a"), MAINTENANT))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Habilitation.demander(admin(3), null, "X", List.of("a"), MAINTENANT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void numeroEtPiecesObligatoires() {
        assertThatThrownBy(() -> Habilitation.demander(medecin(4), null, "  ", List.of("a"), MAINTENANT))
                .hasMessageContaining("numéro");
        assertThatThrownBy(() -> Habilitation.demander(medecin(4), null, "X", List.of(), MAINTENANT))
                .hasMessageContaining("pièce");
        assertThatThrownBy(() -> Habilitation.demander(medecin(4), null, "X", List.of("a", "b", "c", "d"), MAINTENANT))
                .hasMessageContaining("3");
    }

    @Test
    void valideJusquAuJourDExpirationInclus() {
        assertThat(validee(AUJOURDHUI).estValide(AUJOURDHUI)).isTrue();
        Habilitation h = validee(AUJOURDHUI.minusDays(1));
        assertThat(h.estValide(AUJOURDHUI)).isFalse();
        assertThat(h.statutEffectif(AUJOURDHUI)).isEqualTo(StatutHabilitation.EXPIREE);
        assertThat(h.estEnCours(AUJOURDHUI)).isFalse();
    }

    @Test
    void uneSuspendueNEstPasValide() {
        Habilitation h = validee(AUJOURDHUI.plusYears(1));
        h.setStatut(StatutHabilitation.SUSPENDUE);
        assertThat(h.estValide(AUJOURDHUI)).isFalse();
        assertThat(h.estEnCours(AUJOURDHUI)).isTrue();
    }

    @Test
    void laValidationExigeUneDateFuture() {
        Habilitation h = Habilitation.demander(medecin(4), null, "X", List.of("a"), MAINTENANT);
        assertThatThrownBy(() -> h.verifierValidable(null, AUJOURDHUI)).hasMessageContaining("expiration");
        assertThatThrownBy(() -> h.verifierValidable(AUJOURDHUI, AUJOURDHUI)).hasMessageContaining("futur");
        h.verifierValidable(AUJOURDHUI.plusDays(1), AUJOURDHUI);
    }

    @Test
    void transitionsInterdites() {
        Habilitation demandee = Habilitation.demander(medecin(4), null, "X", List.of("a"), MAINTENANT);
        assertThatThrownBy(() -> demandee.verifierSuspendable(AUJOURDHUI)).isInstanceOf(TransitionInterditeException.class);
        assertThatThrownBy(() -> demandee.verifierReactivable(AUJOURDHUI)).isInstanceOf(TransitionInterditeException.class);
        Habilitation validee = validee(AUJOURDHUI.plusYears(1));
        assertThatThrownBy(() -> validee.verifierRejetable(AUJOURDHUI)).isInstanceOf(TransitionInterditeException.class);
        assertThatThrownBy(() -> validee.verifierValidable(AUJOURDHUI.plusYears(2), AUJOURDHUI))
                .isInstanceOf(TransitionInterditeException.class);
    }

    @Test
    void uneHabilitationExpireePendantSaSuspensionNeSeReactivePas() {
        Habilitation h = validee(AUJOURDHUI.minusDays(1));
        h.setStatut(StatutHabilitation.SUSPENDUE);
        assertThatThrownBy(() -> h.verifierReactivable(AUJOURDHUI))
                .isInstanceOf(TransitionInterditeException.class).hasMessageContaining("EXPIREE");
    }

    @Test
    void motifObligatoireEtBorne() {
        assertThatThrownBy(() -> Habilitation.verifierMotif(" ")).hasMessageContaining("motif");
        assertThatThrownBy(() -> Habilitation.verifierMotif("x".repeat(256))).hasMessageContaining("255");
        assertThat(Habilitation.verifierMotif(" Pièce illisible ")).isEqualTo("Pièce illisible");
    }
}
