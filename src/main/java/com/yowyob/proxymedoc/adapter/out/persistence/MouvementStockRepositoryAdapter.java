package com.yowyob.proxymedoc.adapter.out.persistence;

import static org.springframework.data.relational.core.query.Criteria.where;

import org.springframework.data.domain.Sort;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.data.relational.core.query.Query;
import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.MouvementStockRepositoryPort;
import com.yowyob.proxymedoc.domain.model.MouvementStock;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.domain.model.Pagination;
import reactor.core.publisher.Mono;

@Repository
class MouvementStockRepositoryAdapter implements MouvementStockRepositoryPort {

    private final MouvementStockR2dbcRepository repository;
    private final R2dbcEntityTemplate template;

    MouvementStockRepositoryAdapter(MouvementStockR2dbcRepository repository, R2dbcEntityTemplate template) {
        this.repository = repository;
        this.template = template;
    }

    @Override
    public Mono<MouvementStock> save(MouvementStock mouvement) {
        return repository.save(Entites.versEntite(mouvement, MouvementStockEntity.class, MouvementStockEntity::new))
                .cast(MouvementStock.class);
    }

    @Override
    public Mono<Page<MouvementStock>> parStock(Long stockId, Pagination p) {
        Query filtre = Query.query(where("stockId").is(stockId));
        Mono<Long> total = template.count(filtre, MouvementStockEntity.class);
        Mono<java.util.List<MouvementStock>> contenu = template
                .select(filtre.sort(Sort.by(p.inverse(true) ? Sort.Direction.ASC : Sort.Direction.DESC, "id")).limit(p.taille()).offset(p.decalage()),
                        MouvementStockEntity.class)
                .cast(MouvementStock.class)
                .collectList();
        return Mono.zip(contenu, total).map(t -> new Page<>(t.getT1(), p.page(), p.taille(), t.getT2()));
    }
}
