package com.yowyob.proxymedoc.adapter.out.persistence;

import java.util.function.Supplier;
import org.springframework.beans.BeanUtils;

/** Conversion domaine → entité : les propriétés ont les mêmes noms, on les recopie. */
final class Entites {

    private Entites() {
    }

    @SuppressWarnings("unchecked")
    static <D, E extends D> E versEntite(D objet, Class<E> type, Supplier<E> fabrique) {
        if (type.isInstance(objet)) {
            return (E) objet;
        }
        E entite = fabrique.get();
        BeanUtils.copyProperties(objet, entite);
        return entite;
    }
}
