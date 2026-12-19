package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;
import com.yowyob.proxymedoc.domain.model.HoraireException;

@Table("pharmacie_horaire_exception")
public class HoraireExceptionEntity extends HoraireException {

    @Id
    @Override
    public Long getId() {
        return super.getId();
    }
}
