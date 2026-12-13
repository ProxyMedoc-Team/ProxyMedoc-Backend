package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;
import com.yowyob.proxymedoc.domain.model.Reservation;

/** Correspondance de {@link Reservation} avec la table « reservation » (le domaine reste sans annotation). */
@Table("reservation")
public class ReservationEntity extends Reservation {

    @Id
    @Override
    public Long getId() {
        return super.getId();
    }
}
