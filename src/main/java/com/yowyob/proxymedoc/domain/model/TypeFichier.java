package com.yowyob.proxymedoc.domain.model;

import java.util.Set;

/** Catégorie de fichier : extensions acceptées et taille maximale. */
public enum TypeFichier {
    /** Photos : affichées publiquement. */
    IMAGE(Set.of("jpg", "jpeg", "png", "webp"), 10),
    /** Documents légaux et notices : PDF ou scan image. */
    DOCUMENT(Set.of("pdf", "jpg", "jpeg", "png", "webp"), 10),
    /**
     * Ordonnance papier (PAP-01) : donnée de santé, privée. PDF, JPG ou PNG, 5 Mo au plus ; les
     * métadonnées des photos (EXIF : position GPS, appareil…) sont retirées au stockage.
     */
    ORDONNANCE(Set.of("pdf", "jpg", "jpeg", "png"), 5);

    private final Set<String> extensions;
    private final int tailleMaxMo;

    TypeFichier(Set<String> extensions, int tailleMaxMo) {
        this.extensions = extensions;
        this.tailleMaxMo = tailleMaxMo;
    }

    public Set<String> extensions() {
        return extensions;
    }

    public int tailleMaxMo() {
        return tailleMaxMo;
    }

    public long tailleMaxOctets() {
        return tailleMaxMo * 1024L * 1024L;
    }
}
