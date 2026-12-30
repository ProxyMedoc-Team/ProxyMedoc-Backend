package com.yowyob.proxymedoc.adapter.in.web;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/** REG-04 : PDF de texte simple, sans bibliothèque externe. */
final class RecuPdf {

    private static final Charset ENCODAGE = Charset.forName("windows-1252");
    private static final int LIGNES_PAR_PAGE = 48;
    private static final int LARGEUR = 80;

    private RecuPdf() {
    }

    static byte[] ecrire(List<String> texte) {
        List<String> lignes = new ArrayList<>();
        for (String l : texte) {
            String reste = l.replaceAll("\\p{Cntrl}", " ");
            while (reste.length() > LARGEUR) {
                lignes.add(reste.substring(0, LARGEUR));
                reste = "    " + reste.substring(LARGEUR);
            }
            lignes.add(reste);
        }
        int pages = Math.max(1, (lignes.size() + LIGNES_PAR_PAGE - 1) / LIGNES_PAR_PAGE);

        // Objets : 1 catalogue, 2 liste des pages, 3 police, puis (page, contenu) par page.
        List<String> objets = new ArrayList<>();
        StringBuilder enfants = new StringBuilder();
        for (int p = 0; p < pages; p++) {
            enfants.append(4 + 2 * p).append(" 0 R ");
        }
        objets.add("<< /Type /Catalog /Pages 2 0 R >>");
        objets.add("<< /Type /Pages /Kids [ " + enfants + "] /Count " + pages + " >>");
        objets.add("<< /Type /Font /Subtype /Type1 /BaseFont /Courier /Encoding /WinAnsiEncoding >>");
        for (int p = 0; p < pages; p++) {
            StringBuilder contenu = new StringBuilder("BT /F1 10 Tf 15 TL 50 790 Td\n");
            int fin = Math.min(lignes.size(), (p + 1) * LIGNES_PAR_PAGE);
            for (int i = p * LIGNES_PAR_PAGE; i < fin; i++) {
                String l = lignes.get(i).replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)");
                contenu.append('(').append(l).append(") Tj T*\n");
            }
            contenu.append("ET");
            objets.add("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] "
                    + "/Resources << /Font << /F1 3 0 R >> >> /Contents " + (5 + 2 * p) + " 0 R >>");
            objets.add("<< /Length " + contenu.toString().getBytes(ENCODAGE).length + " >>\nstream\n"
                    + contenu + "\nendstream");
        }

        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        ajouter(sortie, "%PDF-1.4\n");
        List<Integer> positions = new ArrayList<>();
        for (int i = 0; i < objets.size(); i++) {
            positions.add(sortie.size());
            ajouter(sortie, (i + 1) + " 0 obj\n" + objets.get(i) + "\nendobj\n");
        }
        int table = sortie.size();
        ajouter(sortie, "xref\n0 " + (objets.size() + 1) + "\n0000000000 65535 f \n");
        for (int position : positions) {
            ajouter(sortie, String.format("%010d 00000 n \n", position));
        }
        ajouter(sortie, "trailer\n<< /Size " + (objets.size() + 1) + " /Root 1 0 R >>\nstartxref\n"
                + table + "\n%%EOF\n");
        return sortie.toByteArray();
    }

    private static void ajouter(ByteArrayOutputStream sortie, String texte) {
        sortie.writeBytes(texte.getBytes(ENCODAGE));
    }
}
