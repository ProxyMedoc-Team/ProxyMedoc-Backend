package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Table;
import com.yowyob.proxymedoc.domain.model.Partage;

@Table("partage_prescription")
public class PartageEntity extends Partage {

    @Override
    @Id
    public Long getId() {
        return super.getId();
    }

    /** Verrou optimiste : déclaré dans le domaine, annoté ici. */
    @Override
    @Version
    public Long getVersion() {
        return super.getVersion();
    }
}
