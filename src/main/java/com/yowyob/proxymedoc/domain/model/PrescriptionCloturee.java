package com.yowyob.proxymedoc.domain.model;

import java.util.UUID;
import com.yowyob.proxymedoc.domain.model.evenement.Evenement;

/**
 * Événement publié quand une prescription émise ne peut plus être servie (annulation du reliquat,
 * expiration ou remplacement). Le bloc Réservation s'y abonne pour libérer les réservations
 * ouvertes : le bloc Ordonnances ne l'appelle jamais directement. Le bloc Notifications prévient le
 * patient et l'officine qui avait le partage.
 *
 * @param pharmacieId officine du partage qui était actif, ou {@code null}
 * @param code code d'affichage de la prescription
 */
public record PrescriptionCloturee(UUID prescriptionId, StatutPrescription statut, Long pharmacieId,
                                   String code, Long patientId) implements Evenement {
}
