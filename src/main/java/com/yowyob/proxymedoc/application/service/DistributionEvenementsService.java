package com.yowyob.proxymedoc.application.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import com.yowyob.proxymedoc.application.port.in.AbonneEvenements;
import com.yowyob.proxymedoc.application.port.in.DistributionEvenementsUseCase;
import com.yowyob.proxymedoc.application.port.out.EvenementsSortantsPort;
import com.yowyob.proxymedoc.domain.model.evenement.EvenementSortant;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * NOT-01 : remet chaque événement de l'outbox à tous les abonnés, l'un après l'autre. Si un abonné
 * échoue (Kernel injoignable...), l'événement entier est rejoué plus tard, avec un délai qui double
 * à chaque essai (5 s, 10 s, 20 s... plafonné à 1 h), puis abandonné après {@value #MAX_TENTATIVES}
 * essais. Les abonnés sont idempotents : un rejeu ne prévient personne deux fois.
 */
@Service
public class DistributionEvenementsService implements DistributionEvenementsUseCase {

    private static final Logger LOGGER = LoggerFactory.getLogger(DistributionEvenementsService.class);

    static final int MAX_TENTATIVES = 10;
    static final int LOT = 50;
    /** Plus long qu'une distribution normale (appels Kernel bornés à 10 s chacun). */
    static final Duration BAIL = Duration.ofMinutes(2);
    private static final Duration DELAI_INITIAL = Duration.ofSeconds(5);
    private static final Duration DELAI_MAX = Duration.ofHours(1);
    private static final int LONGUEUR_ERREUR = 1000;

    private final EvenementsSortantsPort outbox;
    private final List<AbonneEvenements> abonnes;

    public DistributionEvenementsService(EvenementsSortantsPort outbox, List<AbonneEvenements> abonnes) {
        this.outbox = outbox;
        this.abonnes = List.copyOf(abonnes);
    }

    @Override
    public Mono<Long> distribuerLot() {
        return outbox.reserver(LOT, BAIL)
                .concatMap(this::distribuer)
                .filter(Boolean::booleanValue)
                .count();
    }

    private Mono<Boolean> distribuer(EvenementSortant e) {
        if (e.evenement() == null) {
            LOGGER.error("Événement n°{} de type « {} » illisible : abandonné", e.id(), e.type());
            return outbox.abandonner(e.id(), "Type inconnu ou charge illisible").thenReturn(false);
        }
        return Flux.fromIterable(abonnes)
                .concatMap(abonne -> abonne.recevoir(e))
                // defer : marqué traité seulement si tous les abonnés ont réussi.
                .then(Mono.defer(() -> outbox.marquerTraite(e.id())))
                .thenReturn(true)
                .onErrorResume(erreur -> echec(e, erreur).thenReturn(false));
    }

    private Mono<Void> echec(EvenementSortant e, Throwable erreur) {
        int essai = e.tentatives() + 1;
        String message = tronquer(erreur.getClass().getSimpleName() + " : " + erreur.getMessage());
        if (essai >= MAX_TENTATIVES) {
            LOGGER.error("Événement n°{} ({}) abandonné après {} essais : {}", e.id(), e.type(), essai, message);
            return outbox.abandonner(e.id(), message);
        }
        Duration delai = delai(essai);
        LOGGER.warn("Événement n°{} ({}) en échec (essai {}), nouvel essai dans {} s : {}",
                e.id(), e.type(), essai, delai.toSeconds(), message);
        return outbox.reporter(e.id(), LocalDateTime.now().plus(delai), message);
    }

    /** Délai avant l'essai suivant le n-ième échec : 5 s, 10 s, 20 s..., au plus 1 h. */
    static Duration delai(int essai) {
        long secondes = DELAI_INITIAL.toSeconds() << Math.min(essai - 1, 20);
        return secondes >= DELAI_MAX.toSeconds() ? DELAI_MAX : Duration.ofSeconds(secondes);
    }

    private static String tronquer(String s) {
        return s.length() <= LONGUEUR_ERREUR ? s : s.substring(0, LONGUEUR_ERREUR);
    }
}
