package com.yowyob.proxymedoc.application.port.out;

import java.time.LocalDateTime;
import java.util.Map;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** ADM-01 : comptages agrégés, jamais de ligne individuelle. */
public interface StatistiquesRepositoryPort {

    Mono<Map<String, Long>> prescriptionsParStatut();

    Mono<Map<String, Long>> ordonnancesPapierParStatut();

    Mono<Map<String, Long>> reservationsParStatut();

    /** Recherches depuis cette date, avec le compte qui les a faites (null pour un visiteur). */
    Flux<RechercheBrute> recherchesDepuis(LocalDateTime depuis);

    record RechercheBrute(String terme, Long utilisateurId) {
    }
}
