package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;
import com.yowyob.proxymedoc.domain.model.MouvementStock;

@Table("stock_mouvement")
public class MouvementStockEntity extends MouvementStock {

    @Id
    @Override
    public Long getId() {
        return super.getId();
    }
}
