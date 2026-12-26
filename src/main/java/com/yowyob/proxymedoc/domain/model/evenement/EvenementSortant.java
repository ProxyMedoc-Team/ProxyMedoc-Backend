package com.yowyob.proxymedoc.domain.model.evenement;

/**
 * Événement relu de l'outbox, prêt à être distribué.
 *
 * @param id identifiant de la ligne : sert de clé d'idempotence aux abonnés
 * @param evenement l'événement, ou {@code null} si le type est inconnu ou la charge illisible
 * @param tentatives distributions déjà essayées, sans compter celle-ci
 */
public record EvenementSortant(Long id, String type, Evenement evenement, int tentatives) {
}
