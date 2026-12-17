package com.yowyob.proxymedoc.domain.model;

import java.util.UUID;

/**
 * Événement publié quand une prescription émise ne peut plus être servie (annulation du reliquat
 * ou expiration). Le bloc Réservation s'y abonne pour libérer les réservations ouvertes : le bloc
 * Ordonnances ne l'appelle jamais directement.
 *
 * @param pharmacieId officine du partage qui était actif, ou {@code null}
 */
public record PrescriptionCloturee(UUID prescriptionId, StatutPrescription statut, Long pharmacieId) {
}
