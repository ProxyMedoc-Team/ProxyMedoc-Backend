package com.yowyob.proxymedoc.application.port.out;

import java.time.LocalDateTime;
import reactor.core.publisher.Mono;

/**
 * CNF-02 : efface, dans les tables des autres blocs, ce qui n'a pas à être conservé pour un
 * patient dont l'effacement est accepté. À appeler dans la transaction de la décision.
 *
 * <ul>
 *   <li>alertes de disponibilité et notifications : supprimées ;</li>
 *   <li>recherches : détachées du compte (gardées pour les statistiques anonymes) ;</li>
 *   <li>messages écrits par le patient : texte remplacé, le fil de la réservation reste ;</li>
 *   <li>signalements : texte remplacé ;</li>
 *   <li>ordonnances, réservations, reçus : conservés tels quels (traçabilité pharmaceutique).</li>
 * </ul>
 */
public interface AnonymisationPort {

    String TEXTE_EFFACE = "[contenu effacé à la demande du patient]";

    Mono<Void> effacerDonneesPatient(Long patientId, LocalDateTime maintenant);
}
