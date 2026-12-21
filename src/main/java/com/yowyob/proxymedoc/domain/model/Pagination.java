package com.yowyob.proxymedoc.domain.model;

/** TEC-02 : demande de page (page à partir de 0, 20 éléments par défaut, 100 au maximum). */
public record Pagination(int page, int taille) {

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

    public static Pagination de(Integer page, Integer taille) {
        return new Pagination(page == null ? 0 : page, taille == null ? TAILLE_PAR_DEFAUT : taille);
    }

    public long decalage() {
        return (long) page * taille;
    }
}
