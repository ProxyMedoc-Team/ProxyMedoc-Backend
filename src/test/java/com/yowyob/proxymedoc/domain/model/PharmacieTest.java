package com.yowyob.proxymedoc.domain.model;

import static com.yowyob.proxymedoc.domain.model.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class PharmacieTest {

    private static InfosPharmacie infos(String nom, String rue, String quartier, String ville, Double lat, Double lon) {
        return new InfosPharmacie(nom, rue, quartier, ville, null, null, null, null, null, null, lat, lon, null);
    }

    @Test
    void lesDetailsDAdresseConstruisentLAdresseEtUnTexteVideEfface() {
        Pharmacie p = pharmacie(1, StatutPharmacie.VALIDEE);
        p.appliquer(infos(null, " 12 rue Nachtigal ", "Mokolo", "Yaoundé", null, null));
        assertThat(p.adresseComplete(true)).isEqualTo("12 rue Nachtigal, Mokolo, Yaoundé, Cameroun");
        assertThat(p.getAdresse()).isEqualTo("12 rue Nachtigal, Mokolo, Yaoundé");
        p.appliquer(infos(null, null, " ", null, null, null));
        assertThat(p.getQuartier()).isNull();
        assertThat(p.getRue()).isEqualTo("12 rue Nachtigal");
    }

    @Test
    void unePositionHorsDuCamerounEstRefusee() {
        Pharmacie p = pharmacie(1, StatutPharmacie.VALIDEE);
        assertThatThrownBy(() -> p.appliquer(infos(null, null, null, null, 48.85, 2.35)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Cameroun");
        assertThatThrownBy(() -> p.appliquer(infos(null, null, null, null, 3.86, null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void leNomNePeutPasEtreVide() {
        assertThatThrownBy(() -> pharmacie(1, StatutPharmacie.VALIDEE).appliquer(infos("  ", null, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void unePharmacieEnAttenteNestVisibleQueParSonPharmacienEtLAdmin() {
        Pharmacie p = pharmacie(10, StatutPharmacie.EN_ATTENTE);
        assertThat(p.estVisiblePar(null)).isFalse();
        assertThat(p.estVisiblePar(patient(1))).isFalse();
        assertThat(p.estVisiblePar(pharmacien(2, 10L))).isTrue();
        assertThat(p.estVisiblePar(admin(3))).isTrue();
        p.setStatut(StatutPharmacie.VALIDEE);
        assertThat(p.estVisiblePar(null)).isTrue();
    }
}
