package com.yowyob.proxymedoc.domain.model;

import static com.yowyob.proxymedoc.domain.model.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;

class ReservationTest {

    private final Medicament amoxicilline = medicament(5, 10L, "Amoxicilline", "500 mg");
    private final Utilisateur patient = patient(1);
    private final Utilisateur pharmacien = pharmacien(2, 10L);

    private Reservation nouvelle() {
        Reservation r = Reservation.creer(patient.getId(), amoxicilline, 10L, 5, null, null);
        r.setId(100L);
        return r;
    }

    @Test
    void creationParDefautPourSeptJoursEtUneBoite() {
        Reservation r = nouvelle();
        assertThat(r.getStatut()).isEqualTo(StatutReservation.EN_ATTENTE);
        assertThat(r.getQuantite()).isEqualTo(1);
        assertThat(r.getDateExpiration()).isEqualTo(LocalDate.now().plusDays(7));
    }

    @Test
    void refuseUnMedicamentEnRupture() {
        assertThatThrownBy(() -> Reservation.creer(1L, amoxicilline, 10L, 0, 1, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("n'est pas disponible");
    }

    @Test
    void refuseUneQuantiteSuperieureAuStock() {
        assertThatThrownBy(() -> Reservation.creer(1L, amoxicilline, 10L, 2, 3, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Seulement 2 boîte(s)");
    }

    @Test
    void laQuantiteDoitEtrePositive() {
        assertThatThrownBy(() -> Reservation.creer(1L, amoxicilline, 10L, 5, 0, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void lExpirationDoitTomberDansLesTrenteJours() {
        assertThatThrownBy(() -> Reservation.creer(1L, amoxicilline, 10L, 5, 1, LocalDate.now().plusDays(31)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Reservation.creer(1L, amoxicilline, 10L, 5, 1, LocalDate.now().minusDays(1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void laPharmacieConfirmeUneSeuleFois() {
        Reservation r = nouvelle();
        r.changerStatut(pharmacien, StatutReservation.VALIDE, null);
        assertThat(r.getStatut()).isEqualTo(StatutReservation.VALIDE);
        assertThatThrownBy(() -> r.changerStatut(pharmacien, StatutReservation.VALIDE, null))
                .isInstanceOf(TransitionInterditeException.class);
    }

    @Test
    void leRefusExigeUnMotif() {
        Reservation r = nouvelle();
        assertThatThrownBy(() -> r.changerStatut(pharmacien, StatutReservation.REFUSEE, " "))
                .isInstanceOf(IllegalArgumentException.class);
        r.changerStatut(pharmacien, StatutReservation.REFUSEE, " Rupture ");
        assertThat(r.getMotifRefus()).isEqualTo("Rupture");
    }

    @Test
    void uneAutrePharmacieNePeutPasTraiterLaReservation() {
        assertThatThrownBy(() -> nouvelle().changerStatut(pharmacien(3, 99L), StatutReservation.VALIDE, null))
                .isInstanceOf(AccesRefuseException.class);
    }

    @Test
    void seulLePatientPeutAnnuler() {
        Reservation r = nouvelle();
        assertThatThrownBy(() -> r.changerStatut(pharmacien, StatutReservation.ANNULEE, null))
                .isInstanceOf(AccesRefuseException.class);
        assertThatThrownBy(() -> r.changerStatut(patient(9), StatutReservation.ANNULEE, null))
                .isInstanceOf(AccesRefuseException.class);
        r.changerStatut(patient, StatutReservation.ANNULEE, null);
        assertThat(r.getStatut()).isEqualTo(StatutReservation.ANNULEE);
    }

    @Test
    void laPharmacieEnregistreLeRetraitDUneReservationValidee() {
        Reservation r = nouvelle();
        assertThatThrownBy(() -> r.changerStatut(pharmacien, StatutReservation.RETIREE, null))
                .isInstanceOf(TransitionInterditeException.class);
        r.changerStatut(pharmacien, StatutReservation.VALIDE, null);
        assertThatThrownBy(() -> r.changerStatut(patient, StatutReservation.RETIREE, null))
                .isInstanceOf(AccesRefuseException.class);
        assertThatThrownBy(() -> r.changerStatut(pharmacien(3, 99L), StatutReservation.RETIREE, null))
                .isInstanceOf(AccesRefuseException.class);
        r.changerStatut(pharmacien, StatutReservation.RETIREE, null);
        assertThat(r.getStatut()).isEqualTo(StatutReservation.RETIREE);
        assertThatThrownBy(() -> r.changerStatut(patient, StatutReservation.ANNULEE, null))
                .isInstanceOf(TransitionInterditeException.class);
    }

    @Test
    void lExpirationNeSeFixePasALaMain() {
        assertThatThrownBy(() -> nouvelle().changerStatut(pharmacien, StatutReservation.EXPIREE, null))
                .isInstanceOf(TransitionInterditeException.class);
    }

    @Test
    void uneReservationDepasseeExpire() {
        Reservation r = nouvelle();
        r.setDateExpiration(LocalDate.now().minusDays(1));
        assertThat(r.expirerSiDepassee(LocalDate.now())).isTrue();
        assertThat(r.getStatut()).isEqualTo(StatutReservation.EXPIREE);
        assertThat(r.expirerSiDepassee(LocalDate.now())).isFalse();
    }

    @Test
    void visibiliteLimiteeAuxPersonnesConcernees() {
        Reservation r = nouvelle();
        assertThat(r.estVisiblePar(patient)).isTrue();
        assertThat(r.estVisiblePar(pharmacien)).isTrue();
        assertThat(r.estVisiblePar(admin(7))).isTrue();
        assertThat(r.estVisiblePar(patient(9))).isFalse();
        assertThat(r.estVisiblePar(null)).isFalse();
    }
}
