package com.yowyob.proxymedoc.domain.model;

import java.util.List;
import java.util.Locale;

/**
 * TEC-02 : tri commun à toutes les listes, {@code ?tri=champ} (croissant), {@code ?tri=-champ} ou
 * {@code ?tri=champ,desc} (décroissant). Chaque liste publie ses champs permis ; un champ inconnu
 * est refusé (400) plutôt qu'ignoré, pour qu'une faute de frappe se voie.
 */
public record Tri(String champ, boolean descendant) {

    public Tri {
        if (champ == null || champ.isBlank()) {
            throw new IllegalArgumentException("Le champ de tri est obligatoire");
        }
    }

    public static Tri croissant(String champ) {
        return new Tri(champ, false);
    }

    public static Tri decroissant(String champ) {
        return new Tri(champ, true);
    }

    /**
     * @param brut      valeur du paramètre {@code tri} (vide : tri par défaut de la liste)
     * @param permis    champs acceptés par cette liste
     * @param parDefaut tri appliqué sans paramètre (l'ordre historique de la liste)
     */
    public static Tri lire(String brut, List<String> permis, Tri parDefaut) {
        if (brut == null || brut.isBlank()) {
            return parDefaut;
        }
        String valeur = brut.trim();
        boolean desc = false;
        if (valeur.startsWith("-")) {
            desc = true;
            valeur = valeur.substring(1);
        }
        int virgule = valeur.indexOf(',');
        if (virgule >= 0) {
            String sens = valeur.substring(virgule + 1).trim().toLowerCase(Locale.ROOT);
            valeur = valeur.substring(0, virgule);
            switch (sens) {
                case "asc" -> desc = false;
                case "desc" -> desc = true;
                default -> throw new IllegalArgumentException("Sens de tri inconnu : utilisez asc ou desc");
            }
        }
        String champ = valeur.trim();
        if (!permis.contains(champ)) {
            throw new IllegalArgumentException("Tri impossible sur « " + champ + " » ; champs permis : "
                    + String.join(", ", permis));
        }
        return new Tri(champ, desc);
    }
}
