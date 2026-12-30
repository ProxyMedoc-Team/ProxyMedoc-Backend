package com.yowyob.proxymedoc.domain.model;

/** Résultat sans données des lignes ni empreintes du journal. */
public record VerificationAudit(
        boolean valide,
        long evenementsVerifies,
        String anomalie,
        Long sequenceAnomalie) {
}
