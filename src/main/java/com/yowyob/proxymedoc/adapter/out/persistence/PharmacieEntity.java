package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Table;
import com.yowyob.proxymedoc.domain.model.Pharmacie;

/** Correspondance de {@link Pharmacie} avec la table « pharmacie » (le domaine reste sans annotation). */
@Table("pharmacie")
public class PharmacieEntity extends Pharmacie {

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
