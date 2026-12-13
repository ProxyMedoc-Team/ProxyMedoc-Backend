package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;
import com.yowyob.proxymedoc.domain.model.Ordonnance;

/** Correspondance de {@link Ordonnance} avec la table « ordonnance » (le domaine reste sans annotation). */
@Table("ordonnance")
public class OrdonnanceEntity extends Ordonnance {

    @Id
    @Override
    public Long getId() {
        return super.getId();
    }
}
