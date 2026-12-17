package com.yowyob.proxymedoc.adapter.out.persistence;

import java.util.UUID;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Table;
import com.yowyob.proxymedoc.domain.model.Prescription;

@Table("prescription")
public class PrescriptionEntity extends Prescription {

    @Override
    @Id
    public UUID getId() {
        return super.getId();
    }

    /** Verrou optimiste : déclaré dans le domaine, annoté ici. */
    @Override
    @Version
    public Long getVersion() {
        return super.getVersion();
    }
}
