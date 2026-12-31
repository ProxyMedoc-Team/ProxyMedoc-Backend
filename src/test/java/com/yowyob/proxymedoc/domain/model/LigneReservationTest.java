package com.yowyob.proxymedoc.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import org.junit.jupiter.api.Test;

class LigneReservationTest {

    private LigneReservation ligne(int quantite) {
        return LigneReservation.creer(1L, quantite, 500, null);
    }

    @Test
    void uneNouvelleLigneNaRienDelivre() {
        assertEquals(3, ligne(3).getQuantite());
        assertEquals(0, ligne(3).getQuantiteDelivree());
    }

    @Test
    void refuseUneQuantiteHorsLimites() {
        assertThrows(IllegalArgumentException.class, () -> ligne(0));
        assertThrows(IllegalArgumentException.class, () -> ligne(101));
    }

    @Test
    void permetUneDelivrancePartielle() {
        LigneReservation l = ligne(3);
        l.delivrer(2);
        assertEquals(2, l.getQuantiteDelivree());
    }

    @Test
    void refusePlusQueLaQuantiteReservee() {
        assertThrows(IllegalArgumentException.class, () -> ligne(3).delivrer(4));
    }

    @Test
    void refuseUnDeuxiemeRetrait() {
        LigneReservation l = ligne(3);
        l.delivrer(1);
        assertThrows(TransitionInterditeException.class, () -> l.delivrer(1));
    }
}
