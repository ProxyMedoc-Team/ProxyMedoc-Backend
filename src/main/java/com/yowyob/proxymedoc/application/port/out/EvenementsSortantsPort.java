package com.yowyob.proxymedoc.application.port.out;

import java.time.Duration;
import java.time.LocalDateTime;
import com.yowyob.proxymedoc.domain.model.evenement.EvenementSortant;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Outbox côté lecture (NOT-01) : les événements enregistrés par {@link EvenementsPort}, à distribuer
 * une fois la transaction de l'action validée.
 */
public interface EvenementsSortantsPort {

    /**
     * Réserve au plus {@code lot} événements dus, les plus anciens d'abord, pour la durée du
     * {@code bail} : deux distributeurs ne prennent jamais le même événement, et un événement dont
     * le distributeur s'arrête en route est repris à l'expiration du bail.
     */
    Flux<EvenementSortant> reserver(int lot, Duration bail);

    Mono<Void> marquerTraite(Long id);

    /** Échec : nouvel essai à {@code prochainEssai}. */
    Mono<Void> reporter(Long id, LocalDateTime prochainEssai, String erreur);

    /** Échec définitif : l'événement n'est plus repris (il reste consultable en base). */
    Mono<Void> abandonner(Long id, String erreur);
}
