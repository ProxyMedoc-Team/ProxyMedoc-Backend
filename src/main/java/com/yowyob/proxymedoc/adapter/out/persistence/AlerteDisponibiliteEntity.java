package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;
import com.yowyob.proxymedoc.domain.model.AlerteDisponibilite;

@Table("alerte_disponibilite")
public class AlerteDisponibiliteEntity extends AlerteDisponibilite {

    @Id
    @Override
    public Long getId() {
        return super.getId();
    }
}
