package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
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

    @Version
    private Long version;

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }
}
