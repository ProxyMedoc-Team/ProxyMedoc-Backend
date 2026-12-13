package com.yowyob.proxymedoc.application.port.out;

import java.time.LocalDateTime;
import com.yowyob.proxymedoc.domain.model.Recherche;
import reactor.core.publisher.Mono;

public interface RechercheRepositoryPort {
    Mono<Recherche> save(Recherche recherche);
    Mono<Long> countByDateRechercheAfter(LocalDateTime date);
}
