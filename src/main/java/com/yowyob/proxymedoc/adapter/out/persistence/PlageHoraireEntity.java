package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;
import com.yowyob.proxymedoc.domain.model.PlageHoraire;

@Table("pharmacie_horaire")
public class PlageHoraireEntity extends PlageHoraire {

    @Id
    @Override
    public Long getId() {
        return super.getId();
    }
}
