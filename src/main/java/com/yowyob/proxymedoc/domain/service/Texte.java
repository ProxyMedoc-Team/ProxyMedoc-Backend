package com.yowyob.proxymedoc.domain.service;

import java.text.Normalizer;
import java.util.Locale;

/** Comparaison de textes saisis par les patients : sans accents ni majuscules. */
public final class Texte {

    private Texte() {
    }

    /** « Paracétamol » → « paracetamol ». */
    public static String normaliser(String valeur) {
        if (valeur == null) {
            return "";
        }
        return Normalizer.normalize(valeur, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .trim();
    }
}
