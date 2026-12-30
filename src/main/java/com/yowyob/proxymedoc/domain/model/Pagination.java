package com.yowyob.proxymedoc.domain.model;

/**
 * TEC-02 : demande de page (page à partir de 0, 20 éléments par défaut, 100 au maximum) et tri
 * facultatif ({@link Tri} ; {@code null} : ordre par défaut de la liste).
 */
public record Pagination(int page, int taille, Tri tri) {

    public static final int TAILLE_PAR_DEFAUT = 20;
    public static final int TAILLE_MAX = 100;

    public Pagination {
        if (page < 0) {
            throw new IllegalArgumentException("Le numéro de page commence à 0");
        }
        if (taille < 1 || taille > TAILLE_MAX) {
            throw new IllegalArgumentException("La taille de page doit être comprise entre 1 et " + TAILLE_MAX);
        }
    }

    public Pagination(int page, int taille) {
        this(page, taille, null);
    }

    public static Pagination de(Integer page, Integer taille) {
        return de(page, taille, null);
    }

    public static Pagination de(Integer page, Integer taille, Tri tri) {
        return new Pagination(page == null ? 0 : page, taille == null ? TAILLE_PAR_DEFAUT : taille, tri);
    }

    /**
     * Pour une liste triée par date dans un sens fixe : vrai si le tri demandé est l'inverse de
     * l'ordre par défaut ({@code defautDecroissant}).
     */
    public boolean inverse(boolean defautDecroissant) {
        return tri != null && tri.descendant() != defautDecroissant;
    }

    /** Tri demandé, ou celui de la liste si aucun. */
    public Tri triOu(Tri parDefaut) {
        return tri != null ? tri : parDefaut;
    }

    public long decalage() {
        return (long) page * taille;
    }
}
