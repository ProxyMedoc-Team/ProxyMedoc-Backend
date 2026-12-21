package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;
import com.yowyob.proxymedoc.domain.model.Habilitation;

@Table("habilitation")
public class HabilitationEntity extends Habilitation {

    @Id
    @Override
    public Long getId() {
        return super.getId();
    }
}
