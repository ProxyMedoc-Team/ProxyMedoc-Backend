package com.yowyob.proxymedoc.domain.model;

import static com.yowyob.proxymedoc.domain.model.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;

class OrdonnanceTest {

    private final Utilisateur patient = patient(1);
    private final Utilisateur pharmacien = pharmacien(2, 10L);

    private Ordonnance nouvelle() {
        return Ordonnance.envoyer(1L, 10L, "/uploads/ordonnances/fichiers/x.pdf");
    }

    @Test
    void laPharmacieAccepteAvecCommentairePuisMarquePrete() {
        Ordonnance o = nouvelle();
        o.changerStatut(pharmacien, StatutOrdonnance.VALIDEE, " Disponible demain ");
        assertThat(o.getCommentairePharmacie()).isEqualTo("Disponible demain");
        o.changerStatut(pharmacien, StatutOrdonnance.PRETE, null);
        assertThat(o.getStatut()).isEqualTo(StatutOrdonnance.PRETE);
    }

    @Test
    void onNeSautePasDEtape() {
        assertThatThrownBy(() -> nouvelle().changerStatut(pharmacien, StatutOrdonnance.PRETE, null))
                .isInstanceOf(TransitionInterditeException.class);
    }

    @Test
    void leRefusExigeUnMotif() {
        assertThatThrownBy(() -> nouvelle().changerStatut(pharmacien, StatutOrdonnance.REFUSEE, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void lePatientAnnuleMaisPasApresPreparation() {
        Ordonnance o = nouvelle();
        assertThatThrownBy(() -> o.changerStatut(pharmacien, StatutOrdonnance.ANNULEE, null))
                .isInstanceOf(AccesRefuseException.class);
        o.changerStatut(pharmacien, StatutOrdonnance.VALIDEE, null);
        o.changerStatut(pharmacien, StatutOrdonnance.PRETE, null);
        assertThatThrownBy(() -> o.changerStatut(patient, StatutOrdonnance.ANNULEE, null))
                .isInstanceOf(TransitionInterditeException.class);
    }

    /** Donnée médicale : ni l'admin ni une autre pharmacie ne la voient. */
    @Test
    void visibleSeulementParLePatientEtLaPharmacie() {
        Ordonnance o = nouvelle();
        assertThat(o.estVisiblePar(patient)).isTrue();
        assertThat(o.estVisiblePar(pharmacien)).isTrue();
        assertThat(o.estVisiblePar(admin(7))).isFalse();
        assertThat(o.estVisiblePar(pharmacien(3, 99L))).isFalse();
    }
}
