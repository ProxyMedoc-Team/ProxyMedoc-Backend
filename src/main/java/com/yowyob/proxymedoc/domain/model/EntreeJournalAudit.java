package com.yowyob.proxymedoc.domain.model;

/** Ligne relue du journal d'audit : l'événement, son rang dans la chaîne et ses empreintes. */
public record EntreeJournalAudit(long rang, EvenementAudit evenement, String empreintePrecedente, String empreinte) {
}
