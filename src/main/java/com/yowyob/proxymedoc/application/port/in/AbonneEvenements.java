package com.yowyob.proxymedoc.application.port.in;

import com.yowyob.proxymedoc.domain.model.evenement.EvenementSortant;
import reactor.core.publisher.Mono;

/**
 * Un bloc qui réagit aux événements des autres (NOT-01). Appelé après la validation de la
 * transaction qui a publié l'événement, éventuellement plusieurs fois pour le même événement
 * (nouvel essai après une panne) : l'abonné doit être idempotent, en s'appuyant sur
 * {@link EvenementSortant#id()}. Un abonné ignore les événements qui ne le concernent pas.
 */
public interface AbonneEvenements {

    Mono<Void> recevoir(EvenementSortant evenement);
}
