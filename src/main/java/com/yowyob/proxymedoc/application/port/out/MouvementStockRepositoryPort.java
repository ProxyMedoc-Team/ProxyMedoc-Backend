package com.yowyob.proxymedoc.application.port.out;

import com.yowyob.proxymedoc.domain.model.MouvementStock;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.domain.model.Pagination;
import reactor.core.publisher.Mono;

public interface MouvementStockRepositoryPort {

    Mono<MouvementStock> save(MouvementStock mouvement);

    /** Historique d'une offre, du plus récent au plus ancien. */
    Mono<Page<MouvementStock>> parStock(Long stockId, Pagination pagination);
}
