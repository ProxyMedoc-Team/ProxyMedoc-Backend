package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;
import com.yowyob.proxymedoc.domain.model.LigneReservation;

@Table("reservation_ligne")
public class LigneReservationEntity extends LigneReservation {

    @Id
    @Override
    public Long getId() {
        return super.getId();
    }
}
