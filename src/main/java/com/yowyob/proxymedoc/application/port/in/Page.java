package com.yowyob.proxymedoc.application.port.in;

import java.util.List;
import java.util.function.Function;

/**
 * Page d'une liste (TEC-02) : {@code ?page=0&taille=20}, réponse
 * {@code { contenu[], page, taille, total }}.
 */
public record Page<T>(List<T> contenu, int page, int taille, long total) {

    public static final int TAILLE_PAR_DEFAUT = 20;
    public static final int TAILLE_MAX = 100;

    /** Découpe une liste déjà triée. Page et taille hors bornes sont ramenées aux valeurs permises. */
    public static <T> Page<T> de(List<T> tous, Integer page, Integer taille) {
        int t = taille == null || taille < 1 ? TAILLE_PAR_DEFAUT : Math.min(taille, TAILLE_MAX);
        int p = page == null || page < 0 ? 0 : page;
        int debut = (int) Math.min((long) p * t, tous.size());
        int fin = Math.min(debut + t, tous.size());
        return new Page<>(List.copyOf(tous.subList(debut, fin)), p, t, tous.size());
    }

    public <R> Page<R> map(Function<T, R> transformation) {
        return new Page<>(contenu.stream().map(transformation).toList(), page, taille, total);
    }

    /** Nombre total de pages. */
    public int pages() {
        return taille == 0 ? 0 : (int) ((total + taille - 1) / taille);
    }

    /** Même page, autre contenu (après enrichissement de chaque élément). */
    public <R> Page<R> avec(List<R> autreContenu) {
        return new Page<>(autreContenu, page, taille, total);
    }
}
