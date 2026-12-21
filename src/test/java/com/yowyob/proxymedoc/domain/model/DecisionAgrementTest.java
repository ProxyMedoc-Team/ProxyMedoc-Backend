package com.yowyob.proxymedoc.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;

class DecisionAgrementTest {

    @Test
    void cycleDeVie() {
        assertThat(DecisionAgrement.VALIDER.vers()).isEqualTo(StatutPharmacie.VALIDEE);
        DecisionAgrement.VALIDER.verifierDepuis(StatutPharmacie.EN_ATTENTE);
        DecisionAgrement.SUSPENDRE.verifierDepuis(StatutPharmacie.VALIDEE);
        DecisionAgrement.ROUVRIR.verifierDepuis(StatutPharmacie.SUSPENDUE);
        assertThatThrownBy(() -> DecisionAgrement.ROUVRIR.verifierDepuis(StatutPharmacie.REJETEE))
                .isInstanceOf(TransitionInterditeException.class).hasMessageContaining("rouvrir");
        assertThatThrownBy(() -> DecisionAgrement.REJETER.verifierDepuis(StatutPharmacie.VALIDEE))
                .isInstanceOf(TransitionInterditeException.class);
    }

    @Test
    void motif() {
        assertThatThrownBy(() -> DecisionAgrement.SUSPENDRE.verifierMotif(null, true)).hasMessageContaining("motif");
        assertThat(DecisionAgrement.SUSPENDRE.verifierMotif(null, false)).isNull();
        assertThat(DecisionAgrement.VALIDER.verifierMotif("  ", true)).isNull();
        assertThat(DecisionAgrement.REJETER.verifierMotif(" RCCM absent ", true)).isEqualTo("RCCM absent");
        assertThatThrownBy(() -> DecisionAgrement.REJETER.verifierMotif("x".repeat(256), false)).hasMessageContaining("255");
    }

    @Test
    void ancienneRoute() {
        assertThat(DecisionAgrement.pourStatut(StatutPharmacie.EN_ATTENTE, StatutPharmacie.VALIDEE)).isEqualTo(DecisionAgrement.VALIDER);
        assertThat(DecisionAgrement.pourStatut(StatutPharmacie.SUSPENDUE, StatutPharmacie.VALIDEE)).isEqualTo(DecisionAgrement.ROUVRIR);
        assertThat(DecisionAgrement.pourStatut(StatutPharmacie.VALIDEE, StatutPharmacie.SUSPENDUE)).isEqualTo(DecisionAgrement.SUSPENDRE);
        assertThatThrownBy(() -> DecisionAgrement.pourStatut(StatutPharmacie.VALIDEE, StatutPharmacie.VALIDEE))
                .isInstanceOf(TransitionInterditeException.class);
    }
}
