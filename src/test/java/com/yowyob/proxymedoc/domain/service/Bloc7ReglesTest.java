package com.yowyob.proxymedoc.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** ADM-01 (seuil d'anonymat) et CNF-03 (écriture CSV). */
class Bloc7ReglesTest {

    @Test
    void unChiffreDe1A4EstMasqueZeroEtCinqRestentAffiches() {
        assertThat(SeuilAnonymat.masquer(0)).isZero();
        assertThat(SeuilAnonymat.masquer(1)).isNull();
        assertThat(SeuilAnonymat.masquer(4)).isNull();
        assertThat(SeuilAnonymat.masquer(5)).isEqualTo(5L);
        assertThat(SeuilAnonymat.masquer(120)).isEqualTo(120L);
    }

    @Test
    void leCsvEstLisibleParExcelEtEchappeSeparateursEtGuillemets() {
        String csv = Csv.document(List.of("a", "b"), List.of(Arrays.asList("Doliprane; 500", "dit \"fort\""),
                Arrays.asList(null, 12)));
        assertThat(csv).startsWith(Csv.BOM + "a;b\r\n");
        assertThat(csv).contains("\"Doliprane; 500\";\"dit \"\"fort\"\"\"\r\n");
        assertThat(csv).endsWith(";12\r\n");
    }

    @Test
    void uneCelluleQuiRessembleAUneFormuleEstNeutralisee() {
        assertThat(Csv.cellule("=HYPERLINK(\"http://x\")")).isEqualTo("\"'=HYPERLINK(\"\"http://x\"\")\"");
        assertThat(Csv.cellule("+33 6")).isEqualTo("'+33 6");
        assertThat(Csv.cellule("-1+1")).isEqualTo("'-1+1");
        assertThat(Csv.cellule("@SUM(A1)")).isEqualTo("'@SUM(A1)");
        // Un nombre négatif reste un nombre.
        assertThat(Csv.cellule(-3)).isEqualTo("-3");
        assertThat(Csv.cellule("Paracétamol")).isEqualTo("Paracétamol");
    }
}
