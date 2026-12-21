package com.yowyob.proxymedoc.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.domain.model.MouvementStock.Demande;

class MouvementStockTest {

    @Test
    void chaqueTypeDonneSonDeltaOuSaCible() {
        assertThat(Demande.de(TypeMouvement.ENTREE, 10, "Livraison").appliquer(5)).isEqualTo(15);
        assertThat(Demande.de(TypeMouvement.SORTIE, 3, "Casse").appliquer(5)).isEqualTo(2);
        assertThat(Demande.de(TypeMouvement.SORTIE, 3, "Casse").delta()).isEqualTo(-3);
        assertThat(Demande.de(TypeMouvement.AJUSTEMENT, -2, "Erreur de saisie").appliquer(5)).isEqualTo(3);
        Demande inventaire = Demande.de(TypeMouvement.INVENTAIRE, 7, "Comptage mensuel");
        assertThat(inventaire.delta()).isNull();
        assertThat(inventaire.appliquer(40)).isEqualTo(7);
    }

    @Test
    void lesSaisiesInvalidesSontRefusees() {
        assertThatThrownBy(() -> Demande.de(TypeMouvement.ENTREE, 0, "x")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Demande.de(TypeMouvement.SORTIE, -1, "x")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Demande.de(TypeMouvement.AJUSTEMENT, 0, "x")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Demande.de(TypeMouvement.INVENTAIRE, -1, "x")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Demande.de(TypeMouvement.REPRISE, 1, "x")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Demande.de(null, 1, "x")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Demande.de(TypeMouvement.ENTREE, 1, "  ")).hasMessageContaining("motif");
        assertThatThrownBy(() -> Demande.de(TypeMouvement.ENTREE, 1, "m".repeat(256))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void leMouvementAppliqueGardeAvantApresEtAuteur() {
        Stock s = Fixtures.stock(1, 5L, 10L, 0, 100);
        MouvementStock m = MouvementStock.applique(s, Demande.de(TypeMouvement.INVENTAIRE, 4, " Comptage "), 9, 4, 2L);
        assertThat(m.getQuantite()).isEqualTo(-5);
        assertThat(m.getPhysiqueAvant()).isEqualTo(9);
        assertThat(m.getPhysiqueApres()).isEqualTo(4);
        assertThat(m.getMotif()).isEqualTo("Comptage");
        assertThat(m.getAuteurId()).isEqualTo(2L);
        assertThat(m.getStockId()).isEqualTo(1L);
    }
}
