package com.yowyob.proxymedoc.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class TriTest {

    private static final List<String> PERMIS = List.of("date", "prix");

    @Test
    void lesTroisEcrituresSontAcceptees() {
        assertThat(Tri.lire("date", PERMIS, null)).isEqualTo(Tri.croissant("date"));
        assertThat(Tri.lire("-date", PERMIS, null)).isEqualTo(Tri.decroissant("date"));
        assertThat(Tri.lire("prix,desc", PERMIS, null)).isEqualTo(Tri.decroissant("prix"));
        assertThat(Tri.lire(" prix,ASC ", PERMIS, null)).isEqualTo(Tri.croissant("prix"));
    }

    @Test
    void sansParametreLeTriParDefautEstGarde() {
        assertThat(Tri.lire(null, PERMIS, null)).isNull();
        assertThat(Tri.lire(" ", PERMIS, Tri.croissant("prix"))).isEqualTo(Tri.croissant("prix"));
    }

    @Test
    void unChampOuUnSensInconnuEstRefuse() {
        assertThatThrownBy(() -> Tri.lire("nom", PERMIS, null)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("date, prix");
        assertThatThrownBy(() -> Tri.lire("date,haut", PERMIS, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void lInversionSeDeduitDuSensParDefautDeLaListe() {
        assertThat(Pagination.de(0, 20).inverse(true)).isFalse();
        assertThat(Pagination.de(0, 20, Tri.croissant("date")).inverse(true)).isTrue();
        assertThat(Pagination.de(0, 20, Tri.decroissant("date")).inverse(true)).isFalse();
        assertThat(Pagination.de(0, 20, Tri.decroissant("date")).inverse(false)).isTrue();
    }
}
