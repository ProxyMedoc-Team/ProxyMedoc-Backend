package com.yowyob.proxymedoc.application.port.out;

import java.time.LocalDateTime;
import com.yowyob.proxymedoc.domain.model.Garde;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.StatutGarde;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface GardeRepositoryPort {

    Mono<Garde> findById(Long id);

    Mono<Garde> save(Garde garde);

    Flux<Garde> parPharmacie(Long pharmacieId);

    /** statut null = toutes ; les plus récentes demandes d'abord. */
    Mono<Page<Garde>> parStatut(StatutGarde statut, Pagination pagination);

    /** Gardes de ce statut (toutes officines) qui chevauchent [debut, fin[. */
    Flux<Garde> chevauchant(StatutGarde statut, LocalDateTime debut, LocalDateTime fin);

    /**
     * Change le statut seulement s'il vaut encore {@code attendu} (deux admins ne décident pas deux
     * fois). Faux si la garde a été traitée entre-temps.
     */
    Mono<Boolean> changerStatut(Long id, StatutGarde attendu, StatutGarde nouveau, String motif, Long auteurId,
                                LocalDateTime date);
}
