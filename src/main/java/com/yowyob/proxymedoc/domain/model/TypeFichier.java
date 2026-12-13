package com.yowyob.proxymedoc.domain.model;

import java.util.Set;

/** Catégorie de fichier, qui fixe les extensions acceptées. */
public enum TypeFichier {
    /** Photos : affichées publiquement. */
    IMAGE(Set.of("jpg", "jpeg", "png", "webp")),
    /** Documents légaux, notices, ordonnances : PDF ou scan image. */
    DOCUMENT(Set.of("pdf", "jpg", "jpeg", "png", "webp"));

    private final Set<String> extensions;

    TypeFichier(Set<String> extensions) {
        this.extensions = extensions;
    }

    public Set<String> extensions() {
        return extensions;
    }
}
