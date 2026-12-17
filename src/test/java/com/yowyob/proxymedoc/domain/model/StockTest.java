package com.yowyob.proxymedoc.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class StockTest {

    @Test
    void leDisponibleTientCompteDuStockBloque() {
        Stock stock = Fixtures.stock(1, 5L, 10L, 4, 1500);
        stock.setQuantiteBloquee(3);

        assertThat(stock.disponible()).isEqualTo(1);
        assertThat(stock.estDisponible()).isTrue();
    }

    @Test
    void unStockEntierementBloqueNEstPlusDisponible() {
        Stock stock = Fixtures.stock(1, 5L, 10L, 4, 1500);
        stock.setQuantiteBloquee(4);

        assertThat(stock.disponible()).isZero();
        assertThat(stock.estDisponible()).isFalse();
        assertThat(stock.estBloque()).isTrue();
    }

    @Test
    void onNePeutPasDescendreLaQuantiteSousLeStockBloque() {
        Stock stock = Fixtures.stock(1, 5L, 10L, 4, 1500);
        stock.setQuantiteBloquee(3);

        assertThatThrownBy(() -> stock.mettreAJour(2, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("déjà réservée");
    }
}
