package com.yowyob.proxymedoc.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** REG-04 : le PDF écrit à la main doit rester lisible par un lecteur PDF. */
class RecuPdfTest {

    private static final Charset ENCODAGE = Charset.forName("windows-1252");

    private static String lire(byte[] pdf) {
        return new String(pdf, ENCODAGE);
    }

    @Test
    void laTableDesObjetsPointeSurChaqueObjet() {
        String pdf = lire(RecuPdf.ecrire(List.of("ProxyMédoc - Reçu REC-1", "Total : 3000 XAF")));

        assertThat(pdf).startsWith("%PDF-1.4\n").endsWith("%%EOF\n");
        Matcher fin = Pattern.compile("startxref\n(\\d+)\n").matcher(pdf);
        assertThat(fin.find()).isTrue();
        int table = Integer.parseInt(fin.group(1));
        assertThat(pdf.substring(table)).startsWith("xref\n");

        Matcher entree = Pattern.compile("(\\d{10}) 00000 n ").matcher(pdf.substring(table));
        int numero = 1;
        while (entree.find()) {
            int position = Integer.parseInt(entree.group(1));
            assertThat(pdf.substring(position)).startsWith(numero + " 0 obj\n");
            numero++;
        }
        assertThat(numero - 1).isEqualTo(5); // catalogue, pages, police, une page et son contenu
    }

    @Test
    void lesAccentsSontGardesEtLesParenthesesEchappees() {
        String pdf = lire(RecuPdf.ecrire(List.of("Reçu (copie) \\ œuvre")));

        assertThat(pdf).contains("(Reçu \\(copie\\) \\\\ œuvre) Tj");
    }

    @Test
    void unLongRecuPasseSurPlusieursPages() {
        List<String> lignes = new ArrayList<>(Collections.nCopies(100, "Paracétamol 500 mg : 1 x 500 XAF"));

        String pdf = lire(RecuPdf.ecrire(lignes));

        assertThat(pdf).contains("/Count 3");
    }

    @Test
    void uneLigneTropLongueEstCoupee() {
        String pdf = lire(RecuPdf.ecrire(List.of("x".repeat(100))));

        assertThat(pdf).contains("(" + "x".repeat(80) + ") Tj").contains("(    " + "x".repeat(20) + ") Tj");
    }
}
