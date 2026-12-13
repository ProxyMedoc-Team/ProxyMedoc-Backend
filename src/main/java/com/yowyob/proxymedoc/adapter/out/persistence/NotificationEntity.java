package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;
import com.yowyob.proxymedoc.domain.model.Notification;

/** Correspondance de {@link Notification} avec la table « notification » (le domaine reste sans annotation). */
@Table("notification")
public class NotificationEntity extends Notification {

    @Id
    @Override
    public Long getId() {
        return super.getId();
    }
}
