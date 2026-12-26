package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;
import com.yowyob.proxymedoc.domain.model.Signalement;

@Table("signalement")
public class SignalementEntity extends Signalement {

    @Id
    @Override
    public Long getId() {
        return super.getId();
    }
}
