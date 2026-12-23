package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;
import com.yowyob.proxymedoc.domain.model.MessageReservation;

@Table("message_reservation")
public class MessageReservationEntity extends MessageReservation {

    @Id
    @Override
    public Long getId() {
        return super.getId();
    }
}
