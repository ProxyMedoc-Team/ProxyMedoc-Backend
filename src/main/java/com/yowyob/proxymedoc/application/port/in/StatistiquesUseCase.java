package com.yowyob.proxymedoc.application.port.in;

import java.util.Map;
import reactor.core.publisher.Mono;

/** Chiffres du tableau de bord admin. */
public interface StatistiquesUseCase {
    Mono<Map<String, Object>> statistiques();
}
