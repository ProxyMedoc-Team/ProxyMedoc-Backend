package com.yowyob.proxymedoc.domain.service;

import java.util.List;
import java.util.stream.Collectors;

/**
 * CNF-03 : écriture CSV lisible par Excel (séparateur {@code ;}, UTF-8 avec BOM, fin de ligne CRLF).
 * Une cellule qui commence par {@code = + - @} (ou une tabulation, un retour chariot) est préfixée
 * d'une apostrophe : le tableur ne l'exécute pas comme une formule (injection CSV).
 */
public final class Csv {

    public static final String BOM = "\uFEFF";
    public static final char SEPARATEUR = ';';
    private static final String FIN = "\r\n";

    private Csv() {
    }

    public static String document(List<String> entete, List<List<?>> lignes) {
        StringBuilder sb = new StringBuilder(BOM).append(ligne(entete));
        lignes.forEach(l -> sb.append(ligne(l)));
        return sb.toString();
    }

    static String ligne(List<?> cellules) {
        return cellules.stream().map(Csv::cellule).collect(Collectors.joining(String.valueOf(SEPARATEUR))) + FIN;
    }

    static String cellule(Object valeur) {
        if (valeur == null) {
            return "";
        }
        String v = valeur.toString();
        // Les nombres sont écrits tels quels : « -3 » n'est pas une formule.
        if (!(valeur instanceof Number) && !v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0) {
            v = "'" + v;
        }
        boolean entourer = v.indexOf(SEPARATEUR) >= 0 || v.indexOf('"') >= 0 || v.indexOf('\n') >= 0
                || v.indexOf('\r') >= 0;
        return entourer ? '"' + v.replace("\"", "\"\"") + '"' : v;
    }
}
