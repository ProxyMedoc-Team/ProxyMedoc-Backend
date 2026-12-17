package com.yowyob.proxymedoc.application.port.in;

import java.util.UUID;
import reactor.core.publisher.Mono;

/**
 * Suivi des quantités d'une ordonnance (ORD-07), appelé uniquement par le bloc Réservation et
 * délivrance, dans sa propre transaction (les méthodes s'y joignent). Le bloc Ordonnances ne
 * rappelle jamais le bloc Réservation.
 *
 * <ul>
 *   <li>{@link #engager} : à la création d'une réservation sur ordonnance (RES-01) ;</li>
 *   <li>{@link #desengager} : refus, annulation ou expiration de la réservation (RES-02, RES-05) ;</li>
 *   <li>{@link #delivrer} : délivrance (RES-04) ; quand tout est délivré, le partage prend fin (PAR-03).</li>
 * </ul>
 * Erreurs : 404 si la ligne n'appartient pas à l'ordonnance ; 409 si l'ordonnance n'est plus
 * active, n'est pas partagée avec cette officine, ou si la quantité dépasse le reliquat.
 */
public interface PrescriptionsEngagementUseCase {

    Mono<Void> engager(UUID prescriptionId, Long ligneId, Long pharmacieId, int quantite);

    /** Possible même après annulation ou expiration de l'ordonnance (pour libérer). */
    Mono<Void> desengager(UUID prescriptionId, Long ligneId, Long pharmacieId, int quantite);

    Mono<Void> delivrer(UUID prescriptionId, Long ligneId, Long pharmacieId, int quantite);
}
