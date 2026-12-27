package com.yowyob.proxymedoc.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class StockTest {

    private static Stock stock(int physique, int bloque, int seuil) {
        Stock s = Fixtures.stock(1, 5L, 10L, physique, 1000);
        s.setQuantiteBloquee(bloque);
        s.setSeuilAlerte(seuil);
        return s;
    }

    @Test
    void leDisponibleEstLePhysiqueMoinsLeBloque() {
        Stock s = stock(10, 4, 0);
        assertThat(s.physique()).isEqualTo(10);
        assertThat(s.bloque()).isEqualTo(4);
        assertThat(s.disponible()).isEqualTo(6);
        assertThat(stock(3, 3, 0).disponible()).isZero();
    }

    @Test
    void lIndicateurPublicNeDonneJamaisLaQuantite() {
        assertThat(stock(20, 0, 5).indicateur()).isEqualTo(IndicateurStock.DISPONIBLE);
        assertThat(stock(5, 0, 5).indicateur()).isEqualTo(IndicateurStock.STOCK_FAIBLE);
        assertThat(stock(10, 8, 0).indicateur()).isEqualTo(IndicateurStock.STOCK_FAIBLE);
        assertThat(stock(3, 0, 0).indicateur()).isEqualTo(IndicateurStock.DISPONIBLE);
        assertThat(stock(4, 4, 0).indicateur()).isEqualTo(IndicateurStock.RUPTURE);
        Stock nonDelivrable = stock(50, 0, 0);
        nonDelivrable.modifierOffre(null, null, false, null);
        assertThat(nonDelivrable.indicateur()).isEqualTo(IndicateurStock.NON_DELIVRABLE);
    }

    @Test
    void uneOffreNonPublieeDesactiveeOuNonDelivrableNEstPasReservable() {
        assertThat(stock(5, 0, 0).estDisponible()).isTrue();
        Stock s = stock(5, 0, 0);
        s.modifierOffre(null, false, null, null);
        assertThat(s.estDisponible()).isFalse();
        s = stock(5, 0, 0);
        s.modifierOffre(null, null, false, null);
        assertThat(s.estDisponible()).isFalse();
        s = stock(5, 0, 0);
        s.desactiver();
        assertThat(s.estDisponible()).isFalse();
        assertThat(s.estVisibleDuPublic()).isFalse();
        s.reactiver();
        assertThat(s.estDisponible()).isTrue();
        assertThat(stock(5, 5, 0).estDisponible()).isFalse();
    }

    @Test
    void leSeuilNeSeFranchitQuUneFois() {
        assertThat(Stock.seuilFranchi(6, 5, 5)).isTrue();
        assertThat(Stock.seuilFranchi(8, 2, 5)).isTrue();
        assertThat(Stock.seuilFranchi(5, 4, 5)).isFalse();
        assertThat(Stock.seuilFranchi(10, 9, 5)).isFalse();
        assertThat(Stock.seuilFranchi(10, 0, 0)).isFalse();
    }

    @Test
    void lePrixEstEnFrancsEntiersEtBorne() {
        Stock s = stock(1, 0, 0);
        var avant = s.getPrixMaj();
        s.modifierOffre(1500L, null, null, null);
        assertThat(s.getPrixUnitaire()).isEqualTo(1500);
        assertThat(s.getPrixMaj()).isAfterOrEqualTo(avant);
        assertThat(Stock.arrondirPrix(1499.5)).isEqualTo(1500L);
        assertThatThrownBy(() -> s.modifierOffre(-1L, null, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> s.modifierOffre(null, null, null, -2)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Stock.arrondirPrix(Double.NaN)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void uniteDeVente_compareeSansAccentsCasseNiPluriel() {
        Stock s = Stock.nouveau(1L, 1L);
        assertThat(s.estVendueEn("boîte")).isFalse(); // pas d'unité renseignée
        s.definirUniteVente("  Boîtes ");
        assertThat(s.getUniteVente()).isEqualTo("Boîtes");
        assertThat(s.estVendueEn("boite")).isTrue();
        assertThat(s.estVendueEn("BOÎTE")).isTrue();
        assertThat(s.estVendueEn("flacon")).isFalse();
        assertThat(s.estVendueEn(" ")).isFalse();
        s.definirUniteVente(null); // inchangée
        assertThat(s.getUniteVente()).isEqualTo("Boîtes");
        assertThatThrownBy(() -> s.definirUniteVente("  ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> s.definirUniteVente("x".repeat(31))).isInstanceOf(IllegalArgumentException.class);
    }
}
