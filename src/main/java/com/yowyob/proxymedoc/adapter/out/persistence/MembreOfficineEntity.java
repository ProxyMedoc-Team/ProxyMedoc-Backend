package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;
import com.yowyob.proxymedoc.domain.model.MembreOfficine;

@Table("membre_officine")
public class MembreOfficineEntity extends MembreOfficine {

    @Id
    @Override
    public Long getId() {
        return super.getId();
    }
}
