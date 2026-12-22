package com.yowyob.proxymedoc.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CleProduitTest {

    @Test
    void accentsCasseEtEspacesIgnores() {
        assertThat(CleProduit.de("Paracétamol  Biogaran", "500 mg", "Comprimé"))
                .isEqualTo(CleProduit.de(" paracetamol biogaran ", "500MG", "comprime"));
    }

    @Test
    void dosageAvecVirguleOuPoint() {
        assertThat(CleProduit.de("Amoxicilline", "0,5 g", "gélule"))
                .isEqualTo(CleProduit.de("amoxicilline", "0.5g", "gelule"));
    }

    @Test
    void dosageOuFormeDifferentsRestentDistincts() {
        CleProduit ref = CleProduit.de("Amoxicilline", "500 mg", "gélule");
        assertThat(CleProduit.de("Amoxicilline", "1 g", "gélule")).isNotEqualTo(ref);
        assertThat(CleProduit.de("Amoxicilline", "500 mg", "sirop")).isNotEqualTo(ref);
        assertThat(CleProduit.de("Amoxicilline", null, "gélule")).isNotEqualTo(ref);
    }

    @Test
    void ligneEtFicheComparables() {
        Medicament m = Fixtures.medicament(1, 5L, "Ibuprofène", "400 mg");
        m.setFormeGalenique("Comprimé");
        LignePrescription l = LignePrescription.creer(java.util.UUID.randomUUID(), 1,
                new ProduitReference(9L, "IBUPROFENE", "comprime", "400mg", false), "1 par jour", null, 1, "boîte");
        assertThat(CleProduit.de(l)).isEqualTo(CleProduit.de(m));
    }
}
