package com.yowyob.proxymedoc.domain.model;

import com.yowyob.proxymedoc.domain.service.Texte;

/**
 * Identité d'un produit d'un catalogue à l'autre. Il n'y a pas de référentiel commun : chaque
 * officine a son propre catalogue, et deux fiches désignent le même médicament quand leurs
 * dénomination, dosage et forme galénique normalisés sont égaux.
 *
 * <p>Normalisation : sans accents ni majuscules, espaces multiples réduits à un seul ; pour le
 * dosage, la virgule décimale devient un point et les espaces disparaissent (« 0,5 G » = « 0.5g »,
 * « 500 mg » = « 500mg »).
 *
 * <p>C'est la même règle qui interdit les doublons dans un catalogue (STK-01) et qui retrouve, dans
 * le catalogue d'une autre officine, le médicament d'une ligne d'ordonnance.
 */
public record CleProduit(String denomination, String dosage, String forme) {

    public static CleProduit de(String denomination, String dosage, String forme) {
        return new CleProduit(texte(denomination), texte(dosage).replace(',', '.').replace(" ", ""), texte(forme));
    }

    public static CleProduit de(Medicament m) {
        return de(m.getDenomination(), m.getDosage(), m.getFormeGalenique());
    }

    public static CleProduit de(LignePrescription l) {
        return de(l.getDenomination(), l.getDosage(), l.getForme());
    }

    private static String texte(String valeur) {
        return Texte.normaliser(valeur).replaceAll("\\s+", " ");
    }
}
